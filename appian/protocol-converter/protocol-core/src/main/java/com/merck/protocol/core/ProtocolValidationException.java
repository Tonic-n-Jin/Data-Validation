package com.merck.protocol.core;

import java.util.List;

/** The input was parsed but breaks one or more business rules. All violations are reported at once. */
public class ProtocolValidationException extends ProtocolConversionException {

    private final List<String> violations;

    public ProtocolValidationException(List<String> violations) {
        super("Protocol data is invalid: " + String.join("; ", violations));
        this.violations = List.copyOf(violations);
    }

    public List<String> getViolations() {
        return violations;
    }
}
