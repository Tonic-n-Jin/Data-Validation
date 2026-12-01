# Protocol Converter

Converts clinical study protocols between structured JSON and Word `.docx`, for two consumers:

| Module | What it is | Who uses it |
|---|---|---|
| `protocol-core` | Thin JAR. JDK 17 + Jackson + Apache POI (OOXML) + SLF4J API. No Spring, no DB. | Appian plugin / smart service, and `protocol-service` |
| `protocol-service` | Spring Boot 3.5 REST wrapper around `protocol-core` | Appian integrations (HTTP), other systems |

Both consumers run the exact same parsing, validation and conversion code, so they behave identically.

```
protocol-converter/
├── pom.xml                          parent: modules + versions (inherits Boot's BOM for version management only)
├── Dockerfile
├── protocol-core/
│   └── src/main/java/com/merck/protocol/core/
│       ├── ProtocolConverter.java           public API (2 methods)
│       ├── DefaultProtocolConverter.java    implementation (JSON in/out, template, error translation)
│       ├── DocxMapping.java                 THE mapping layer: layout + writer + reader
│       ├── ProtocolValidator.java           business rules (both directions)
│       ├── ProtocolConversionException.java ├─ MalformedInputException
│       │                                    └─ ProtocolValidationException
│       └── model/ProtocolDocument.java      JSON contract as records
│   └── src/main/resources/com/merck/protocol/core/
│       ├── protocol-template.docx           Word template (styles, header)
│       ├── protocol-schema.json             JSON Schema (documentation)
│       └── sample-protocol.json             sample payload (used by both modules' tests)
└── protocol-service/
    └── src/main/java/com/merck/protocol/service/
        ├── ProtocolServiceApplication.java  main + converter bean + OpenAPI info
        ├── ProtocolController.java          POST /generate, POST /extract
        └── ApiExceptionHandler.java         RFC 7807 problem details
```

## Build

Requires JDK 17+ and Maven 3.9+.

```bash
mvn clean install
```

## Run the service

```bash
java -jar protocol-service/target/protocol-service-1.0.0-SNAPSHOT.jar
# or: docker build -t protocol-service . && docker run --rm -p 8080:8080 protocol-service
```

- Swagger UI: http://localhost:8080/swagger-ui.html (OpenAPI JSON: `/v3/api-docs`)
- Health: http://localhost:8080/actuator/health (`/liveness`, `/readiness` for Kubernetes)

```bash
SAMPLE=protocol-core/src/main/resources/com/merck/protocol/core/sample-protocol.json

# JSON -> DOCX
curl -o protocol.docx -H "Content-Type: application/json" --data-binary @$SAMPLE \
     http://localhost:8080/api/v1/protocol/generate

# DOCX -> JSON
curl -F "file=@protocol.docx" http://localhost:8080/api/v1/protocol/extract
```

### Endpoints

| Endpoint | Request | Success |
|---|---|---|
| `POST /api/v1/protocol/generate` | `application/json` protocol payload | `200`, `.docx` bytes, `Content-Disposition: attachment; filename="protocol.docx"` |
| `POST /api/v1/protocol/extract` | `multipart/form-data`, part name `file` (max 10 MB) | `200`, `application/json` protocol payload |

Every error is `application/problem+json`:

| Status | When | Example |
|---|---|---|
| 400 | Malformed JSON, unknown/misspelled field, wrong type, file isn't a `.docx`, missing part | `{"title":"Malformed input","detail":"Invalid JSON at line 1, column 2: ..."}` |
| 413 | Upload over `spring.servlet.multipart.max-file-size` | |
| 415 | Wrong `Content-Type` | |
| 422 | Parsed, but breaks protocol rules. **All** violations are listed in `errors` | `{"title":"Invalid protocol data","errors":["studyId is required","cro is required"]}` |
| 500 | Unexpected failure (logged server-side; no internals returned) | |

## Using `protocol-core` in Appian

```bash
mvn -pl protocol-core -am clean package
# -> protocol-core/target/protocol-core-1.0.0-SNAPSHOT.jar

mvn -pl protocol-core dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib
# -> protocol-core/target/lib/*.jar  (Jackson, POI + its commons-*, xmlbeans, log4j-api, slf4j-api)
```

Put the core JAR and everything in `target/lib` in the plugin's `META-INF/lib/`. Then:

```java
// Thread-safe; create once and reuse.
private static final ProtocolConverter CONVERTER = new DefaultProtocolConverter();
// or with a template stored in Appian: new DefaultProtocolConverter(templateBytes)

byte[] docx = CONVERTER.jsonToDocx(json);       // e.g. json from a!toJson(...)
String json = CONVERTER.docxToJson(docxBytes);  // feed to a!fromJson(...) and write to Oracle
```

Catch `MalformedInputException` / `ProtocolValidationException` (the latter exposes `getViolations()` for display) and treat the base `ProtocolConversionException` as a system error.

Notes for the plugin:
- The core never touches a database; Appian keeps owning Oracle transactions.
- No SLF4J binding is included; the host supplies one. POI logs through `log4j-api`. If the host has no Log4j provider, POI's own log lines are dropped (conversion still works); add `log4j-to-slf4j` if you want them.
- POI's zip-bomb limits (`ZipSecureFile`) are JVM-global, so the library leaves them alone. The service tightens them at startup (`protocol.docx.max-entry-bytes`); set them in the plugin too if users can upload arbitrary files.
- Check the jars in `target/lib` against what Appian already bundles (see Risks).

## JSON contract (schema 1.0)

- Java: `protocol-core/.../model/ProtocolDocument.java` (source of truth)
- JSON Schema: `protocol-core/src/main/resources/com/merck/protocol/core/protocol-schema.json` (with field docs)
- Sample: `protocol-core/src/main/resources/com/merck/protocol/core/sample-protocol.json`

Required: `schemaVersion` (`"1.0"`), `studyId` (letters, digits, `. _ -`, max 64), `title`, `phase`, `sponsor.name`, `cro.name`, at least one `objectives` entry with level `PRIMARY` (every objective needs ≥ 1 endpoint), and at least one inclusion and one exclusion criterion. Optional: `protocolVersion`, `therapeuticArea`, contact name/email, `plannedEnrollment` (> 0), `timeline` (`name` + ISO `plannedDate`). Unknown fields are rejected so typos never silently drop data.

### Evolving the schema

To add a field:
1. Add a component to the record in `ProtocolDocument` (or a nested record).
2. Add the property to `protocol-schema.json`. `bundledSchemaMatchesJavaRecords` fails until you do.
3. Add any rule to `ProtocolValidator`.
4. Map it in `DocxMapping`: add a `Field` (metadata row) or a `Section` plus its write/read code. `roundTripPreservesEveryField` will fail until the field survives JSON → DOCX → JSON.
5. Add it to `sample-protocol.json`.

For breaking changes (renames, removals, type changes), bump `ProtocolDocument.SCHEMA_VERSION` and coordinate with Appian. Unknown fields are rejected, so an older service will reject payloads from a newer client.

## Replacing the sample template and layout

**Look and feel (no code change).** Open `protocol-template.docx` in Word and restyle it: fonts, colors, header/footer, logo, cover page. Generated content is appended *after* whatever the template body contains. Keep these style IDs defined (they are Word's built-ins): `Title`, `Heading1`, `ListParagraph`, `TableGrid`. Templates can also be supplied at runtime via `new DefaultProtocolConverter(bytes)`.

**Structure (code change in `DocxMapping` only).** The layout is documented at the top of `DocxMapping`, and the writer and reader sit side by side so they can't drift apart:
- `Section` lists body headings. The first label is written, and every label is accepted on read, e.g. `"Study Objectives and Endpoints"`. Heading numbers (`5.1`), case and trailing colons are ignored.
- `Field` lists metadata table rows, with aliases (e.g. `"Protocol Number"` → `studyId`).
- Content under headings that aren't mapped is ignored, and an unmapped heading ends the current section, so later prose never leaks into criteria.

To onboard real legacy protocols, put a few anonymised examples in a test (see `readsHumanAuthoredDocument...`) and extend the aliases and rules until they parse.

## Assumptions and decisions

- **Spring Boot 3.5.16**, the latest 3.x as specified. It is also the final open-source 3.x release: 3.x OSS support ended June 30, 2026. `protocol-core` has no Spring dependency, so moving the service to Boot 4.x only touches `protocol-service`.
- **POI 5.5.1** (stable 5.x line). POI 6.0.0 exists but is a new major version and hasn't been evaluated.
- **Synchronous only.** Each conversion is a single in-memory pass, so the optional async pattern was left out (YAGNI). Revisit if documents grow large or callers time out.
- **Binary response** for `/generate`: Appian integrations can save the response body straight to a document. Base64-in-JSON was not added.
- **Multipart only** for `/extract`. Appian integrations support multipart; a raw-binary variant was not added.
- **Generic download filename** (`protocol.docx`). The controller passes the JSON straight through to the core without parsing it, and Appian names the stored document itself.
- **Strict extraction.** A document that is missing required data is rejected with every problem listed (422), so the JSON returned to Appian is always valid for `/generate`. If the business wants partial extraction with gaps for a user to fill in, that's a deliberate change to `DefaultProtocolConverter.docxToJson`.
- **Validation is hand-written**, not Bean Validation, to keep Hibernate Validator out of the Appian JAR. Max lengths (255/4000) are placeholders for the real Oracle column sizes.
- Deliberate shortcuts are marked with `ponytail:` comments (`grep -rn "ponytail:" .`): literal criterion numbering, ISO-only dates, built-in heading style detection, no traversal into content controls or text boxes, and a loose email check.

## Risks / not done

- **No authentication.** Put the service behind the gateway, mTLS or an OAuth2 resource server before exposing it.
- **JSON body size** isn't capped in the app (Tomcat only limits form posts). Cap it at the gateway or ingress.
- **Appian classloading** hasn't been verified. If the Appian version bundles its own POI or Jackson, test for conflicts, and consider shading/relocating them if needed.
- **Legacy documents** that use content controls, text boxes, faked headings or non-ISO dates won't fully extract until the `ponytail:` items are addressed for those documents.
- The Dockerfile hasn't been built in CI yet.
