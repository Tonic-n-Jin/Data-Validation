package com.merck.protocol.core;

/** The input could not be parsed at all: invalid JSON, wrong JSON types, or bytes that are not a .docx. */
public class MalformedInputException extends ProtocolConversionException {

    public MalformedInputException(String message) {
        super(message);
    }

    public MalformedInputException(String message, Throwable cause) {
        super(message, cause);
    }
}
