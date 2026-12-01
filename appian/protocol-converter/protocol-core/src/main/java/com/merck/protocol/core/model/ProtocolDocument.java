package com.merck.protocol.core.model;

import java.time.LocalDate;
import java.util.List;

/**
 * Root of the protocol JSON contract (schema version {@value #SCHEMA_VERSION}).
 * <p>
 * This is the single source of truth for the shape of the JSON. The JSON Schema at
 * {@code com/merck/protocol/core/protocol-schema.json} documents the same contract for
 * non-Java consumers; {@code ProtocolSchemaTest} fails the build if the two drift apart.
 * <p>
 * Records are deliberately dumb: no validation here (see {@code ProtocolValidator}), only
 * null lists are normalised to empty lists so callers never null-check collections.
 */
public record ProtocolDocument(
        String schemaVersion,
        String studyId,
        String title,
        String protocolVersion,
        String phase,
        String therapeuticArea,
        Organization sponsor,
        Organization cro,
        Integer plannedEnrollment,
        List<Objective> objectives,
        List<String> inclusionCriteria,
        List<String> exclusionCriteria,
        List<Milestone> timeline) {

    public static final String SCHEMA_VERSION = "1.0";

    public ProtocolDocument {
        objectives = objectives == null ? List.of() : objectives;
        inclusionCriteria = inclusionCriteria == null ? List.of() : inclusionCriteria;
        exclusionCriteria = exclusionCriteria == null ? List.of() : exclusionCriteria;
        timeline = timeline == null ? List.of() : timeline;
    }

    /** Sponsor or CRO. Only {@code name} is required. */
    public record Organization(String name, String contactName, String contactEmail) {
    }

    /** One row of the "Objectives and Endpoints" table. */
    public record Objective(ObjectiveLevel level, String description, List<String> endpoints) {
        public Objective {
            endpoints = endpoints == null ? List.of() : endpoints;
        }
    }

    public enum ObjectiveLevel {
        PRIMARY, SECONDARY, EXPLORATORY
    }

    /** One row of the "Study Timeline" table. */
    public record Milestone(String name, LocalDate plannedDate) {
    }
}
