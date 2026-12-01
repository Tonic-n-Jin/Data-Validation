package com.merck.protocol.service;

import com.merck.protocol.core.DefaultProtocolConverter;
import com.merck.protocol.core.ProtocolConverter;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@OpenAPIDefinition(info = @Info(
        title = "Protocol Conversion API",
        version = "v1",
        description = "Converts clinical study protocols between structured JSON (schema 1.0) and Word .docx."))
public class ProtocolServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProtocolServiceApplication.class, args);
    }

    @Bean
    ProtocolConverter protocolConverter(@Value("${protocol.docx.max-entry-bytes}") long maxEntryBytes) {
        // POI's zip-bomb limits are JVM-global, so the process owner (this app, not the library) sets them.
        ZipSecureFile.setMaxEntrySize(maxEntryBytes);
        return new DefaultProtocolConverter();
    }
}
