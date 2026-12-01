package com.merck.protocol.core;

/**
 * Public, framework-agnostic entry point of protocol-core.
 * <p>
 * Implementations must be thread-safe so a single instance can be shared
 * (Spring singleton bean, static field in an Appian smart service, etc.).
 */
public interface ProtocolConverter {

    /**
     * Generate a protocol .docx from a JSON payload that follows schema version 1.0.
     *
     * @throws MalformedInputException     the payload is not parseable JSON of the expected shape
     * @throws ProtocolValidationException the JSON parsed but violates business rules
     * @throws ProtocolConversionException any other failure while building the document
     */
    byte[] jsonToDocx(String json) throws ProtocolConversionException;

    /**
     * Extract the structured protocol data from a .docx that follows the protocol layout.
     * The returned JSON is always valid input for {@link #jsonToDocx(String)}.
     *
     * @throws MalformedInputException     the bytes are not a readable .docx
     * @throws ProtocolValidationException the document was read but required data is missing or invalid
     * @throws ProtocolConversionException any other failure while reading the document
     */
    String docxToJson(byte[] docxBytes) throws ProtocolConversionException;
}
