package com.merck.protocol.service;

import com.merck.protocol.core.MalformedInputException;
import com.merck.protocol.core.ProtocolConversionException;
import com.merck.protocol.core.ProtocolConverter;
import com.merck.protocol.core.model.ProtocolDocument;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;
import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

/**
 * Thin HTTP adapter. All parsing, validation and conversion happen in protocol-core, so the REST
 * service and the Appian JAR behave identically. The JSON body is passed to the core as a raw
 * string on purpose: Spring's ObjectMapper settings never get a say in the contract.
 */
@RestController
@RequestMapping("/api/v1/protocol")
@Tag(name = "Protocol conversion")
@ApiResponse(responseCode = "400", description = "Malformed JSON or not a .docx",
        content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE))
@ApiResponse(responseCode = "422", description = "Parsed, but violates protocol rules (see `errors`)",
        content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE))
class ProtocolController {

    static final String DOCX_VALUE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final MediaType DOCX = MediaType.parseMediaType(DOCX_VALUE);

    private final ProtocolConverter converter;

    ProtocolController(ProtocolConverter converter) {
        this.converter = converter;
    }

    @Operation(summary = "Generate a protocol .docx from structured JSON")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProtocolDocument.class)))
    @ApiResponse(responseCode = "200", description = "The generated document",
            content = @Content(mediaType = DOCX_VALUE, schema = @Schema(type = "string", format = "binary")))
    @PostMapping(path = "/generate", consumes = APPLICATION_JSON_VALUE)
    ResponseEntity<byte[]> generate(@RequestBody String json) throws ProtocolConversionException {
        byte[] docx = converter.jsonToDocx(json);
        return ResponseEntity.ok()
                .contentType(DOCX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("protocol.docx").build().toString())
                .body(docx);
    }

    @Operation(summary = "Extract structured JSON from a protocol .docx")
    @ApiResponse(responseCode = "200", description = "The extracted protocol data",
            content = @Content(mediaType = APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProtocolDocument.class)))
    @PostMapping(path = "/extract", consumes = MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<String> extract(@RequestPart("file") MultipartFile file) throws ProtocolConversionException, IOException {
        if (file.isEmpty()) {
            throw new MalformedInputException("Uploaded file is empty");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(converter.docxToJson(file.getBytes()));
    }
}
