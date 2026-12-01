package com.merck.protocol.core;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.merck.protocol.core.model.ProtocolDocument;
import org.apache.poi.UnsupportedFileFormatException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.openxml4j.exceptions.InvalidOperationException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Default {@link ProtocolConverter}: Jackson for JSON, Apache POI for .docx, layout in {@link DocxMapping}.
 * <p>
 * Thread-safe and cheap to share: the template is held as immutable bytes and every call opens
 * its own POI document from them.
 */
public final class DefaultProtocolConverter implements ProtocolConverter {

    private static final Logger log = LoggerFactory.getLogger(DefaultProtocolConverter.class);
    private static final String BUNDLED_TEMPLATE = "protocol-template.docx";

    // FAIL_ON_UNKNOWN_PROPERTIES is on by default, so misspelled fields are rejected, not silently dropped.
    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .build();

    private final byte[] template;

    /** Uses the template bundled in this JAR. */
    public DefaultProtocolConverter() {
        this(loadBundledTemplate());
    }

    /**
     * Uses a caller-supplied Word template (e.g. one stored as an Appian document). Generated content
     * is appended after the template's body, so cover pages, headers and footers are preserved.
     * The template must define the style IDs listed in {@link DocxMapping}.
     */
    public DefaultProtocolConverter(byte[] templateDocx) {
        Objects.requireNonNull(templateDocx, "templateDocx");
        this.template = templateDocx.clone();
        try (XWPFDocument ignored = open(template)) {
            // fail fast at startup rather than on the first request
        } catch (MalformedInputException | IOException e) {
            throw new IllegalArgumentException("templateDocx is not a readable .docx", e);
        }
    }

    @Override
    public byte[] jsonToDocx(String json) throws ProtocolConversionException {
        ProtocolDocument protocol = parse(json);
        List<String> violations = ProtocolValidator.validate(protocol);
        if (!violations.isEmpty()) {
            throw new ProtocolValidationException(violations);
        }
        try (XWPFDocument doc = open(template); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            DocxMapping.write(protocol, doc);
            doc.write(out);
            log.info("Generated protocol document for study {} ({} bytes)", protocol.studyId(), out.size());
            return out.toByteArray();
        } catch (IOException e) {
            throw new ProtocolConversionException("Failed to generate protocol document", e);
        }
    }

    @Override
    public String docxToJson(byte[] docxBytes) throws ProtocolConversionException {
        if (docxBytes == null || docxBytes.length == 0) {
            throw new MalformedInputException("Document is empty");
        }
        List<String> problems = new ArrayList<>();
        ProtocolDocument protocol;
        try (XWPFDocument doc = open(docxBytes)) {
            protocol = DocxMapping.read(doc, problems);
        } catch (IOException e) {
            throw new ProtocolConversionException("Failed to read protocol document", e);
        }
        problems.addAll(ProtocolValidator.validate(protocol));
        if (!problems.isEmpty()) {
            throw new ProtocolValidationException(problems);
        }
        log.info("Extracted protocol data for study {}", protocol.studyId());
        try {
            return mapper.writeValueAsString(protocol);
        } catch (JsonProcessingException e) {
            throw new ProtocolConversionException("Failed to serialize protocol data", e);
        }
    }

    private ProtocolDocument parse(String json) throws MalformedInputException {
        if (json == null || json.isBlank()) {
            throw new MalformedInputException("JSON payload is empty");
        }
        try {
            return mapper.readValue(json, ProtocolDocument.class);
        } catch (JsonProcessingException e) {
            JsonLocation at = e.getLocation();
            String where = at == null ? "" : " at line " + at.getLineNr() + ", column " + at.getColumnNr();
            throw new MalformedInputException("Invalid JSON" + where + ": " + e.getOriginalMessage(), e);
        }
    }

    private static XWPFDocument open(byte[] docx) throws MalformedInputException {
        try {
            return new XWPFDocument(new ByteArrayInputStream(docx));
        } catch (IOException | UnsupportedFileFormatException | POIXMLException | InvalidOperationException e) {
            // POI's ZipSecureFile also rejects zip bombs here (surfaces as IOException).
            throw new MalformedInputException("Not a readable .docx document", e);
        }
    }

    private static byte[] loadBundledTemplate() {
        try (InputStream in = DefaultProtocolConverter.class.getResourceAsStream(BUNDLED_TEMPLATE)) {
            if (in == null) {
                throw new IllegalStateException("Bundled template not found: " + BUNDLED_TEMPLATE);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
