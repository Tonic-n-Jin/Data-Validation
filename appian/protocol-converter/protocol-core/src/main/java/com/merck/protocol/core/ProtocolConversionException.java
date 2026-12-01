package com.merck.protocol.core;

/**
 * Base of the protocol-core exception hierarchy. Thrown directly only for unexpected
 * failures (treat as a server error); the subclasses describe caller mistakes.
 * <pre>
 * ProtocolConversionException          unexpected failure        (REST: 500)
 *  ├─ MalformedInputException          unparseable JSON / .docx  (REST: 400)
 *  └─ ProtocolValidationException      parsed, but invalid data  (REST: 422)
 * </pre>
 */
public class ProtocolConversionException extends Exception {

    public ProtocolConversionException(String message) {
        super(message);
    }

    public ProtocolConversionException(String message, Throwable cause) {
        super(message, cause);
    }
}
