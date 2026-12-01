package com.merck.protocol.core;

import com.merck.protocol.core.model.ProtocolDocument;
import com.merck.protocol.core.model.ProtocolDocument.Milestone;
import com.merck.protocol.core.model.ProtocolDocument.Objective;
import com.merck.protocol.core.model.ProtocolDocument.ObjectiveLevel;
import com.merck.protocol.core.model.ProtocolDocument.Organization;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * THE mapping layer: the protocol document layout, plus its writer and reader, in one place so
 * they cannot drift apart. When the production template/layout arrives, this file (and its test)
 * is what changes.
 *
 * <pre>
 * [Title style]      title
 * [2-col table]      metadata rows: label | value         (see {@link Field})
 * [Heading1]         Objectives and Endpoints
 * [3-col table]      Level | Objective | Endpoints (one paragraph per endpoint)
 * [Heading1]         Inclusion Criteria  -> one paragraph per criterion
 * [Heading1]         Exclusion Criteria  -> one paragraph per criterion
 * [Heading1]         Study Timeline
 * [2-col table]      Milestone | Planned Date (ISO yyyy-MM-dd)
 * </pre>
 *
 * Reading is lenient about cosmetics (heading numbering like "5.1", case, trailing colons,
 * label aliases, header rows) but never guesses data: anything it cannot parse is reported.
 */
final class DocxMapping {

    // Style IDs that must exist in the template's styles.xml (Word built-in IDs).
    static final String STYLE_TITLE = "Title";
    static final String STYLE_HEADING = "Heading1";
    static final String STYLE_LIST = "ListParagraph";
    static final String STYLE_TABLE = "TableGrid";

    private static final String OBJECTIVES_HEADER = "Level";
    private static final String TIMELINE_HEADER = "Milestone";
    private static final Pattern HEADING_NUMBER = Pattern.compile("^\\d+(\\.\\d+)*\\.?\\s+");
    private static final Pattern ITEM_NUMBER = Pattern.compile("^\\d+[.)]\\s+");

    /** Body sections. First label is written; every label is accepted when reading. */
    enum Section {
        OBJECTIVES("Objectives and Endpoints", "Study Objectives and Endpoints", "Objectives"),
        INCLUSION("Inclusion Criteria"),
        EXCLUSION("Exclusion Criteria"),
        TIMELINE("Study Timeline", "Timeline");

        final List<String> labels;

        Section(String... labels) {
            this.labels = List.of(labels);
        }

        static Optional<Section> of(String text) {
            return Arrays.stream(values()).filter(s -> matches(s.labels, text)).findFirst();
        }
    }

    /** Metadata table rows. First label is written; every label is accepted when reading. */
    enum Field {
        STUDY_ID("Study ID", "Protocol Number", "Protocol ID"),
        PROTOCOL_VERSION("Protocol Version"),
        PHASE("Phase", "Study Phase"),
        THERAPEUTIC_AREA("Therapeutic Area"),
        SPONSOR("Sponsor"),
        SPONSOR_CONTACT("Sponsor Contact"),
        SPONSOR_EMAIL("Sponsor Email"),
        CRO("CRO", "Contract Research Organization"),
        CRO_CONTACT("CRO Contact"),
        CRO_EMAIL("CRO Email"),
        PLANNED_ENROLLMENT("Planned Enrollment", "Number of Participants");

        final List<String> labels;

        Field(String... labels) {
            this.labels = List.of(labels);
        }

        static Optional<Field> of(String text) {
            return Arrays.stream(values()).filter(f -> matches(f.labels, text)).findFirst();
        }
    }

    private DocxMapping() {
    }

    // ---------------------------------------------------------------- write

    /** Appends the protocol to {@code doc} (the template), after any fixed template content. */
    static void write(ProtocolDocument p, XWPFDocument doc) {
        paragraph(doc, STYLE_TITLE, p.title());

        Map<Field, String> meta = new LinkedHashMap<>();
        meta.put(Field.STUDY_ID, p.studyId());
        meta.put(Field.PROTOCOL_VERSION, p.protocolVersion());
        meta.put(Field.PHASE, p.phase());
        meta.put(Field.THERAPEUTIC_AREA, p.therapeuticArea());
        meta.put(Field.SPONSOR, p.sponsor().name());
        meta.put(Field.SPONSOR_CONTACT, p.sponsor().contactName());
        meta.put(Field.SPONSOR_EMAIL, p.sponsor().contactEmail());
        meta.put(Field.CRO, p.cro().name());
        meta.put(Field.CRO_CONTACT, p.cro().contactName());
        meta.put(Field.CRO_EMAIL, p.cro().contactEmail());
        meta.put(Field.PLANNED_ENROLLMENT, p.plannedEnrollment() == null ? null : p.plannedEnrollment().toString());
        meta.values().removeIf(v -> v == null || v.isBlank());
        XWPFTable metaTable = table(doc, meta.size(), 2);
        int row = 0;
        for (Map.Entry<Field, String> e : meta.entrySet()) {
            cell(metaTable, row, 0, List.of(e.getKey().labels.get(0)), true);
            cell(metaTable, row++, 1, List.of(e.getValue()), false);
        }

        paragraph(doc, STYLE_HEADING, Section.OBJECTIVES.labels.get(0));
        XWPFTable objectives = table(doc, p.objectives().size() + 1, 3);
        header(objectives, OBJECTIVES_HEADER, "Objective", "Endpoints");
        for (int i = 0; i < p.objectives().size(); i++) {
            Objective o = p.objectives().get(i);
            cell(objectives, i + 1, 0, List.of(displayName(o.level())), false);
            cell(objectives, i + 1, 1, List.of(o.description()), false);
            cell(objectives, i + 1, 2, o.endpoints(), false);
        }

        writeCriteria(doc, Section.INCLUSION, p.inclusionCriteria());
        writeCriteria(doc, Section.EXCLUSION, p.exclusionCriteria());

        if (!p.timeline().isEmpty()) {
            paragraph(doc, STYLE_HEADING, Section.TIMELINE.labels.get(0));
            XWPFTable timeline = table(doc, p.timeline().size() + 1, 2);
            header(timeline, TIMELINE_HEADER, "Planned Date");
            for (int i = 0; i < p.timeline().size(); i++) {
                Milestone m = p.timeline().get(i);
                cell(timeline, i + 1, 0, List.of(m.name()), false);
                cell(timeline, i + 1, 1, List.of(m.plannedDate().toString()), false);
            }
        }

        doc.getProperties().getCoreProperties().setTitle(p.title());
    }

    private static void writeCriteria(XWPFDocument doc, Section section, List<String> criteria) {
        paragraph(doc, STYLE_HEADING, section.labels.get(0));
        // ponytail: numbers are literal text, not Word auto-numbering (which needs per-list restart
        // plumbing). Switch if the production template demands it; the reader already handles both.
        for (int i = 0; i < criteria.size(); i++) {
            paragraph(doc, STYLE_LIST, (i + 1) + ". " + criteria.get(i));
        }
    }

    private static void paragraph(XWPFDocument doc, String style, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setStyle(style);
        p.createRun().setText(text);
    }

    private static XWPFTable table(XWPFDocument doc, int rows, int cols) {
        XWPFTable t = doc.createTable(rows, cols);
        t.setStyleID(STYLE_TABLE);
        t.setWidth("100%");
        return t;
    }

    private static void header(XWPFTable t, String... titles) {
        t.getRow(0).setRepeatHeader(true);
        for (int c = 0; c < titles.length; c++) {
            cell(t, 0, c, List.of(titles[c]), true);
        }
    }

    /** One paragraph per line inside the cell. */
    private static void cell(XWPFTable t, int row, int col, List<String> lines, boolean bold) {
        XWPFTableCell cell = t.getRow(row).getCell(col);
        for (int i = 0; i < lines.size(); i++) {
            XWPFParagraph p = i == 0 ? cell.getParagraphs().get(0) : cell.addParagraph();
            var run = p.createRun();
            run.setBold(bold);
            run.setText(lines.get(i));
        }
    }

    private static String displayName(ObjectiveLevel level) {
        String n = level.name();
        return n.charAt(0) + n.substring(1).toLowerCase(Locale.ROOT);
    }

    // ----------------------------------------------------------------- read

    /**
     * Reads a protocol back out of {@code doc}. Parse problems (bad date, unknown level, ...) are
     * appended to {@code problems}; the returned document holds whatever could be read.
     */
    static ProtocolDocument read(XWPFDocument doc, List<String> problems) {
        String title = null;
        Map<Field, String> meta = new EnumMap<>(Field.class);
        List<Objective> objectives = new ArrayList<>();
        List<String> inclusion = new ArrayList<>();
        List<String> exclusion = new ArrayList<>();
        List<Milestone> timeline = new ArrayList<>();
        boolean preamble = true; // before the first heading, where the metadata table lives
        Section section = null;  // null = inside a heading we don't map; its content is ignored

        // ponytail: walks top-level paragraphs/tables only. Content wrapped in block-level content
        // controls (XWPFSDT) or text boxes is skipped; add traversal if real protocols use them.
        for (IBodyElement element : doc.getBodyElements()) {
            if (element instanceof XWPFParagraph p) {
                String text = p.getText().strip();
                if (text.isEmpty()) {
                    continue;
                }
                if (title == null && STYLE_TITLE.equals(p.getStyleID())) {
                    title = text;
                } else if (isHeading(p)) {
                    preamble = false;
                    section = Section.of(text).orElse(null);
                } else if (section == Section.INCLUSION) {
                    inclusion.add(ITEM_NUMBER.matcher(text).replaceFirst(""));
                } else if (section == Section.EXCLUSION) {
                    exclusion.add(ITEM_NUMBER.matcher(text).replaceFirst(""));
                }
            } else if (element instanceof XWPFTable t) {
                if (preamble) {
                    readMetadata(t, meta);
                } else if (section == Section.OBJECTIVES) {
                    readObjectives(t, objectives, problems);
                } else if (section == Section.TIMELINE) {
                    readTimeline(t, timeline, problems);
                }
            }
        }

        return new ProtocolDocument(
                ProtocolDocument.SCHEMA_VERSION,
                meta.get(Field.STUDY_ID),
                title,
                meta.get(Field.PROTOCOL_VERSION),
                meta.get(Field.PHASE),
                meta.get(Field.THERAPEUTIC_AREA),
                organization(meta, Field.SPONSOR, Field.SPONSOR_CONTACT, Field.SPONSOR_EMAIL),
                organization(meta, Field.CRO, Field.CRO_CONTACT, Field.CRO_EMAIL),
                enrollment(meta.get(Field.PLANNED_ENROLLMENT), problems),
                objectives, inclusion, exclusion, timeline);
    }

    // ponytail: relies on Word's built-in heading style IDs ("Heading1".."Heading9"). Documents that
    // fake headings with bold Normal text, or use localized style IDs, need an extra rule here.
    private static boolean isHeading(XWPFParagraph p) {
        return p.getStyleID() != null && p.getStyleID().startsWith("Heading");
    }

    private static void readMetadata(XWPFTable t, Map<Field, String> meta) {
        for (XWPFTableRow row : t.getRows()) {
            if (row.getTableCells().size() >= 2) {
                String value = text(row.getCell(1));
                Field.of(text(row.getCell(0))).ifPresent(f -> {
                    if (!value.isEmpty()) {
                        meta.put(f, value);
                    }
                });
            }
        }
    }

    private static void readObjectives(XWPFTable t, List<Objective> out, List<String> problems) {
        List<XWPFTableRow> rows = t.getRows();
        for (int r = 0; r < rows.size(); r++) {
            List<XWPFTableCell> cells = rows.get(r).getTableCells();
            String levelText = cells.isEmpty() ? "" : text(cells.get(0));
            if (levelText.equalsIgnoreCase(OBJECTIVES_HEADER) || rowIsBlank(cells)) {
                continue;
            }
            if (cells.size() < 3) {
                problems.add("Objectives table row " + (r + 1) + ": expected 3 columns, found " + cells.size());
                continue;
            }
            ObjectiveLevel level = null;
            try {
                level = ObjectiveLevel.valueOf(levelText.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                problems.add("Objectives table row " + (r + 1) + ": unknown level '" + levelText
                        + "' (expected " + Arrays.toString(ObjectiveLevel.values()) + ")");
            }
            out.add(new Objective(level, emptyToNull(text(cells.get(1))), lines(cells.get(2))));
        }
    }

    private static void readTimeline(XWPFTable t, List<Milestone> out, List<String> problems) {
        List<XWPFTableRow> rows = t.getRows();
        for (int r = 0; r < rows.size(); r++) {
            List<XWPFTableCell> cells = rows.get(r).getTableCells();
            String name = cells.isEmpty() ? "" : text(cells.get(0));
            if (name.equalsIgnoreCase(TIMELINE_HEADER) || rowIsBlank(cells)) {
                continue;
            }
            if (cells.size() < 2) {
                problems.add("Timeline table row " + (r + 1) + ": expected 2 columns, found " + cells.size());
                continue;
            }
            String dateText = text(cells.get(1));
            LocalDate date = null;
            try {
                date = LocalDate.parse(dateText);
            } catch (DateTimeParseException e) {
                // ponytail: ISO dates only. Add DateTimeFormatter patterns here if legacy docs use "01-Mar-2027".
                problems.add("Timeline table row " + (r + 1) + ": date '" + dateText + "' is not yyyy-MM-dd");
            }
            out.add(new Milestone(emptyToNull(name), date));
        }
    }

    private static Organization organization(Map<Field, String> meta, Field name, Field contact, Field email) {
        if (meta.get(name) == null && meta.get(contact) == null && meta.get(email) == null) {
            return null;
        }
        return new Organization(meta.get(name), meta.get(contact), meta.get(email));
    }

    private static Integer enrollment(String value, List<String> problems) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.replace(",", ""));
        } catch (NumberFormatException e) {
            problems.add("Planned Enrollment '" + value + "' is not a whole number");
            return null;
        }
    }

    /** Non-blank paragraph texts of a cell, one entry per paragraph. */
    private static List<String> lines(XWPFTableCell cell) {
        return cell.getParagraphs().stream().map(p -> p.getText().strip()).filter(s -> !s.isEmpty()).toList();
    }

    private static String text(XWPFTableCell cell) {
        return String.join(" ", lines(cell));
    }

    private static boolean rowIsBlank(List<XWPFTableCell> cells) {
        return cells.stream().allMatch(c -> text(c).isEmpty());
    }

    private static String emptyToNull(String s) {
        return s.isEmpty() ? null : s;
    }

    /** Case-insensitive label match that ignores heading numbers ("5.1 "), trailing colons and extra spaces. */
    private static boolean matches(List<String> labels, String text) {
        String normalized = HEADING_NUMBER.matcher(text.strip()).replaceFirst("")
                .replaceAll("\\s+", " ").replaceFirst(":$", "").strip();
        return labels.stream().anyMatch(normalized::equalsIgnoreCase);
    }
}
