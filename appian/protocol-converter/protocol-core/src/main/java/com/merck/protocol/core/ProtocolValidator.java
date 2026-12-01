package com.merck.protocol.core;

import com.merck.protocol.core.model.ProtocolDocument;
import com.merck.protocol.core.model.ProtocolDocument.Milestone;
import com.merck.protocol.core.model.ProtocolDocument.Objective;
import com.merck.protocol.core.model.ProtocolDocument.ObjectiveLevel;
import com.merck.protocol.core.model.ProtocolDocument.Organization;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Business rules for {@link ProtocolDocument}. Applied in both directions, so generated
 * documents and extracted JSON obey the same contract.
 * <p>
 * Hand-written on purpose: Bean Validation would drag Hibernate Validator into the Appian JAR.
 * Max lengths mirror Oracle VARCHAR2 sizes; align them with the real Appian data model.
 */
final class ProtocolValidator {

    // Also guarantees studyId is safe to use in file names and logs.
    private static final Pattern STUDY_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    // ponytail: deliberately loose email check; full RFC 5322 parsing is not worth it here.
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final int SHORT = 255;
    private static final int LONG = 4000;

    private ProtocolValidator() {
    }

    static List<String> validate(ProtocolDocument p) {
        List<String> v = new ArrayList<>();
        if (p == null) {
            return List.of("payload must be a JSON object");
        }
        if (!ProtocolDocument.SCHEMA_VERSION.equals(p.schemaVersion())) {
            v.add("schemaVersion must be \"" + ProtocolDocument.SCHEMA_VERSION + "\"");
        }
        if (text(v, "studyId", p.studyId(), true, 64) && !STUDY_ID.matcher(p.studyId()).matches()) {
            v.add("studyId may contain only letters, digits, '.', '_' and '-'");
        }
        text(v, "title", p.title(), true, LONG);
        text(v, "protocolVersion", p.protocolVersion(), false, 50);
        text(v, "phase", p.phase(), true, 50);
        text(v, "therapeuticArea", p.therapeuticArea(), false, SHORT);
        organization(v, "sponsor", p.sponsor());
        organization(v, "cro", p.cro());
        if (p.plannedEnrollment() != null && p.plannedEnrollment() < 1) {
            v.add("plannedEnrollment must be greater than 0");
        }
        objectives(v, p.objectives());
        textList(v, "inclusionCriteria", p.inclusionCriteria());
        textList(v, "exclusionCriteria", p.exclusionCriteria());
        for (int i = 0; i < p.timeline().size(); i++) {
            Milestone m = p.timeline().get(i);
            String f = "timeline[" + i + "]";
            if (m == null) {
                v.add(f + " must not be null");
                continue;
            }
            text(v, f + ".name", m.name(), true, SHORT);
            if (m.plannedDate() == null) {
                v.add(f + ".plannedDate is required");
            }
        }
        return v;
    }

    private static void objectives(List<String> v, List<Objective> objectives) {
        if (objectives.isEmpty()) {
            v.add("objectives must contain at least one entry");
            return;
        }
        boolean hasPrimary = false;
        for (int i = 0; i < objectives.size(); i++) {
            Objective o = objectives.get(i);
            String f = "objectives[" + i + "]";
            if (o == null) {
                v.add(f + " must not be null");
                continue;
            }
            if (o.level() == null) {
                v.add(f + ".level is required");
            }
            hasPrimary |= o.level() == ObjectiveLevel.PRIMARY;
            text(v, f + ".description", o.description(), true, LONG);
            textList(v, f + ".endpoints", o.endpoints());
        }
        if (!hasPrimary) {
            v.add("objectives must include at least one PRIMARY objective");
        }
    }

    private static void organization(List<String> v, String field, Organization org) {
        if (org == null) {
            v.add(field + " is required");
            return;
        }
        text(v, field + ".name", org.name(), true, SHORT);
        text(v, field + ".contactName", org.contactName(), false, SHORT);
        if (text(v, field + ".contactEmail", org.contactEmail(), false, SHORT)
                && !EMAIL.matcher(org.contactEmail()).matches()) {
            v.add(field + ".contactEmail is not a valid email address");
        }
    }

    /** Non-empty list of non-blank strings. */
    private static void textList(List<String> v, String field, List<String> values) {
        if (values.isEmpty()) {
            v.add(field + " must contain at least one entry");
        }
        for (int i = 0; i < values.size(); i++) {
            text(v, field + "[" + i + "]", values.get(i), true, LONG);
        }
    }

    /** @return true when a value is present and within length, so callers can run further checks on it */
    private static boolean text(List<String> v, String field, String value, boolean required, int max) {
        if (value == null || value.isBlank()) {
            if (required) {
                v.add(field + " is required");
            }
            return false;
        }
        if (value.length() > max) {
            v.add(field + " must be at most " + max + " characters");
            return false;
        }
        return true;
    }
}
