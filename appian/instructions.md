I'll build the full Maven project in my workspace, run `mvn clean install` to confirm it compiles and the tests pass, then send it to you as a zip. First I'm checking the Ponytail methodology from your project instructions, your notes on this service, and the build toolchain.

All styles I need (Title, Heading1, TableGrid, ListParagraph) exist in a clean template. Writing the POMs now.

Core compiles and all its tests pass. Quick check on test count, then I'll silence the POI log4j warning in tests and move to the service.

Everything behaves end to end against the real jar. Rendering the generated document to check how it looks:

Confirmed: 3.5.16 is the final open-source 3.x release, so I'll call that out. Writing the README, Dockerfile, and ignore files.

The project is built: `mvn clean install` passes with all 13 tests green (7 in core, 6 in the service). I also ran the packaged service jar and called both endpoints with curl. A document generated from the sample JSON and extracted again gives back the identical JSON. `protocol-core` pulls in only Jackson, POI and SLF4J at runtime, with no Spring.

Your project instructions point to the Ponytail methodology, so I followed it: no layers that weren't asked for, and deliberate shortcuts are marked with `ponytail:` comments.

**Decisions you should know about**
- **Spring Boot 3.5.16 instead of 3.3/3.4.** It's the latest 3.x, but it was also the last free 3.x release: open-source support for 3.x ended June 30, 2026. Since the core has no Spring in it, moving to Boot 4.x later only touches `protocol-service`.
- **The JSON is passed to the core as a raw string,** not parsed by Spring first. That way Appian calling the jar and Appian calling the REST service get exactly the same parsing and validation.
- **Extraction is strict.** A document missing required data is rejected with every problem listed in one response, so the JSON Appian gets back is always valid input for `/generate`. If the business wants partial extraction that a user then completes, that's a one-method change.
- **The Word template is a real .docx in the core jar,** and you can also pass your own template as bytes. Someone can restyle it in Word without touching code. All the document layout logic is in one file, `DocxMapping`, which is where you'd adapt to the real protocol format.
- **Left out on purpose:** the optional async pattern, raw-binary upload on `/extract`, and base64 responses. Each is noted in the README.

**Not checked / risks**
- **There's no authentication on the service.** It has to sit behind your gateway, mTLS or OAuth2 before anything else can reach it.
- **I haven't verified the jar inside Appian.** If your Appian version bundles its own POI or Jackson, the versions could clash.
- **Real legacy protocols will probably need tuning.** The reader skips content controls and text boxes, only reads ISO dates, and only recognises Word's built-in heading styles. Those spots are marked with `ponytail:` comments.
- **I didn't build the Dockerfile** (no Docker here).
- **The JSON request body has no size limit** in the app. Set one at the gateway.

**Your action items**
1. Swap the 255/4000 length limits in `ProtocolValidator` for your real Oracle column sizes.
2. Put two or three anonymised real protocols into a test and extend the heading and label aliases until they extract.

The two attachments are `protocol-converter.zip`, the full repo, and `sample-generated-protocol.docx`, so you can see the output. I also saved the README to this project's docs.