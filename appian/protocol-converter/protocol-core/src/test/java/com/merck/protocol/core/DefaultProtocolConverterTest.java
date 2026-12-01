package com.merck.protocol.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.merck.protocol.core.model.ProtocolDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefaultProtocolConverterTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final ProtocolConverter converter = new DefaultProtocolConverter();

    @Test
    void roundTripPreservesEveryField() throws Exception {
        String sample = resource("sample-protocol.json");

        String extracted = converter.docxToJson(converter.jsonToDocx(sample));

        assertThat(JSON.readTree(extracted)).isEqualTo(JSON.readTree(sample));
    }

    @Test
    void generatedDocumentKeepsTemplateContentAndUsesLayoutStyles() throws Exception {
        byte[] docx = converter.jsonToDocx(resource("sample-protocol.json"));

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            assertThat(doc.getHeaderList().get(0).getText()).contains("CONFIDENTIAL"); // from the template
            assertThat(doc.getParagraphs())
                    .filteredOn(p -> "Heading1".equals(p.getStyleID()))
                    .extracting(XWPFParagraph::getText)
                    .containsExactly("Objectives and Endpoints", "Inclusion Criteria", "Exclusion Criteria", "Study Timeline");
            assertThat(doc.getParagraphs().get(0).getStyleID()).isEqualTo("Title");
        }
    }

    @Test
    void readsHumanAuthoredDocumentWithNumberedHeadingsAliasesAndUnmappedSections() throws Exception {
        byte[] docx = docx(d -> {
            para(d, "Title", "Legacy Protocol Title");
            table(d, new String[][]{
                    {"Protocol Number:", "MK-1234-002"}, {"Study Phase", "Phase 3"},
                    {"Sponsor", "Merck Sharp & Dohme LLC"}, {"CRO", "Example CRO"},
                    {"Planned Enrollment", "1,200"}});
            para(d, "Heading1", "1. Introduction");
            para(d, null, "Background prose that must be ignored.");
            para(d, "Heading1", "3. Study Objectives and Endpoints");
            table(d, new String[][]{{"primary", "Show efficacy", "PASI 90 at Week 12"}}); // no header row
            para(d, "Heading2", "5.1 Inclusion Criteria:");
            para(d, null, "1) Age 18 years or older");
            para(d, null, "Signed informed consent");
            para(d, "Heading2", "5.2 Exclusion Criteria");
            para(d, null, "2. Prior biologic therapy");
            para(d, "Heading1", "6. Statistical Considerations");
            para(d, null, "This paragraph must not become an exclusion criterion.");
        });

        JsonNode result = JSON.readTree(converter.docxToJson(docx));

        assertThat(result.get("studyId").asText()).isEqualTo("MK-1234-002");
        assertThat(result.get("phase").asText()).isEqualTo("Phase 3");
        assertThat(result.get("plannedEnrollment").asInt()).isEqualTo(1200);
        assertThat(result.at("/objectives/0/level").asText()).isEqualTo("PRIMARY");
        assertThat(result.get("inclusionCriteria")).extracting(JsonNode::asText)
                .containsExactly("Age 18 years or older", "Signed informed consent");
        assertThat(result.get("exclusionCriteria")).extracting(JsonNode::asText)
                .containsExactly("Prior biologic therapy");
        assertThat(result.get("timeline")).isEmpty();
    }

    @Test
    void reportsEveryDocumentProblemAtOnce() throws Exception {
        byte[] docx = docx(d -> {
            para(d, "Heading1", "Objectives and Endpoints");
            table(d, new String[][]{{"Level", "Objective", "Endpoints"}, {"Key Secondary", "Something", "Endpoint"}});
            para(d, "Heading1", "Study Timeline");
            table(d, new String[][]{{"Database Lock", "Q3 2027"}});
        });

        assertThatThrownBy(() -> converter.docxToJson(docx))
                .isInstanceOfSatisfying(ProtocolValidationException.class, e -> assertThat(e.getViolations())
                        .anyMatch(v -> v.contains("unknown level 'Key Secondary'"))
                        .anyMatch(v -> v.contains("'Q3 2027' is not yyyy-MM-dd"))
                        .contains("studyId is required", "title is required", "sponsor is required",
                                "inclusionCriteria must contain at least one entry"));
    }

    @Test
    void reportsEveryJsonViolationAtOnce() throws Exception {
        ObjectNode json = (ObjectNode) JSON.readTree(resource("sample-protocol.json"));
        json.put("studyId", "MK 9999/../001");
        ((ObjectNode) json.get("sponsor")).put("contactEmail", "not-an-email");
        json.get("objectives").forEach(o -> ((ObjectNode) o).put("level", "SECONDARY"));
        ((ArrayNode) json.get("inclusionCriteria")).add(" ");

        assertThatThrownBy(() -> converter.jsonToDocx(json.toString()))
                .isInstanceOfSatisfying(ProtocolValidationException.class, e -> assertThat(e.getViolations())
                        .containsExactlyInAnyOrder(
                                "studyId may contain only letters, digits, '.', '_' and '-'",
                                "sponsor.contactEmail is not a valid email address",
                                "objectives must include at least one PRIMARY objective",
                                "inclusionCriteria[4] is required"));
    }

    @Test
    void rejectsUnparseableInput() {
        assertThatThrownBy(() -> converter.jsonToDocx("{not json")).isInstanceOf(MalformedInputException.class);
        assertThatThrownBy(() -> converter.jsonToDocx("{\"studyld\": \"typo\"}"))
                .isInstanceOf(MalformedInputException.class).hasMessageContaining("studyld");
        assertThatThrownBy(() -> converter.jsonToDocx(" ")).isInstanceOf(MalformedInputException.class);
        assertThatThrownBy(() -> converter.docxToJson("plain text".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(MalformedInputException.class);
        assertThatThrownBy(() -> converter.docxToJson(new byte[0])).isInstanceOf(MalformedInputException.class);
        assertThatThrownBy(() -> new DefaultProtocolConverter("x".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** The JSON Schema is documentation; this keeps it from drifting away from the Java records. */
    @Test
    void bundledSchemaMatchesJavaRecords() throws Exception {
        JsonNode schema = JSON.readTree(resource("protocol-schema.json"));

        assertThat(names(schema.get("properties"))).isEqualTo(components(ProtocolDocument.class));
        Map.of("Organization", ProtocolDocument.Organization.class,
                "Objective", ProtocolDocument.Objective.class,
                "Milestone", ProtocolDocument.Milestone.class).forEach((def, type) ->
                assertThat(names(schema.at("/$defs/" + def + "/properties"))).as(def).isEqualTo(components(type)));
    }

    // ---------------------------------------------------------------- helpers

    private static String resource(String name) throws IOException {
        try (InputStream in = DefaultProtocolConverter.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] docx(Consumer<XWPFDocument> body) throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            body.accept(doc);
            doc.write(out);
            return out.toByteArray();
        }
    }

    private static void para(XWPFDocument doc, String style, String text) {
        XWPFParagraph p = doc.createParagraph();
        if (style != null) {
            p.setStyle(style);
        }
        p.createRun().setText(text);
    }

    private static void table(XWPFDocument doc, String[][] rows) {
        XWPFTable t = doc.createTable(rows.length, rows[0].length);
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length; c++) {
                t.getRow(r).getCell(c).setText(rows[r][c]);
            }
        }
    }

    private static Set<String> names(JsonNode properties) {
        Set<String> names = new HashSet<>();
        properties.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static Set<String> components(Class<?> record) {
        return Arrays.stream(record.getRecordComponents()).map(RecordComponent::getName).collect(Collectors.toSet());
    }
}
