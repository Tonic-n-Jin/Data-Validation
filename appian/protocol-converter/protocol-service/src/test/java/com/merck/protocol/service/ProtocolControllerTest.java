package com.merck.protocol.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;
import static org.springframework.http.MediaType.TEXT_PLAIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProtocolControllerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String GENERATE = "/api/v1/protocol/generate";
    private static final String EXTRACT = "/api/v1/protocol/extract";

    @Autowired
    private MockMvc mvc;

    @Test
    void generateReturnsDocxAttachment() throws Exception {
        byte[] body = mvc.perform(post(GENERATE).contentType(APPLICATION_JSON).content(sample()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(ProtocolController.DOCX))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment; filename=\"protocol.docx\"")))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(new String(body, 0, 2, StandardCharsets.US_ASCII)).isEqualTo("PK"); // zip container
    }

    @Test
    void extractReturnsTheSameJsonThatGeneratedTheDocument() throws Exception {
        byte[] docx = mvc.perform(post(GENERATE).contentType(APPLICATION_JSON).content(sample()))
                .andReturn().getResponse().getContentAsByteArray();

        String extracted = mvc.perform(multipart(EXTRACT).file(new MockMultipartFile("file", "p.docx", ProtocolController.DOCX_VALUE, docx)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(JSON.readTree(extracted)).isEqualTo(JSON.readTree(sample()));
    }

    @Test
    void malformedJsonIs400ProblemDetail() throws Exception {
        mvc.perform(post(GENERATE).contentType(APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Malformed input"));
    }

    @Test
    void ruleViolationsAre422WithEveryError() throws Exception {
        ObjectNode json = (ObjectNode) JSON.readTree(sample());
        json.remove("studyId");
        json.remove("cro");

        mvc.perform(post(GENERATE).contentType(APPLICATION_JSON).content(json.toString()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0]").value("studyId is required"))
                .andExpect(jsonPath("$.errors[1]").value("cro is required"));
    }

    @Test
    void badRequestsAreRejectedWithProblemDetails() throws Exception {
        mvc.perform(multipart(EXTRACT).file(new MockMultipartFile("file", "x.docx", null, "not a docx".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Not a readable .docx document"));
        mvc.perform(multipart(EXTRACT))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(APPLICATION_PROBLEM_JSON));
        mvc.perform(post(GENERATE).contentType(TEXT_PLAIN).content(sample()))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(APPLICATION_PROBLEM_JSON));
    }

    @Test
    void healthAndOpenApiAreExposed() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/protocol/generate']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/protocol/extract']").exists())
                .andExpect(jsonPath("$.components.schemas.ProtocolDocument").exists());
    }

    private static String sample() throws IOException {
        // Shipped inside the protocol-core JAR, so both modules test against the same payload.
        try (InputStream in = ProtocolControllerTest.class.getResourceAsStream("/com/merck/protocol/core/sample-protocol.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
