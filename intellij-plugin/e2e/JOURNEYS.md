# Visual journeys in IntelliJ

Use a disposable sandbox with a single editor tab and English UI. The test drives
the live JCEF page and saves changes to the open model. Use a fresh project
for each run. Keep the local test port isolated.

1. Launch the sandbox with the JCEF development port configured on loopback.
2. In an empty directory named greetings or contacts, choose New → Modux Model,
   then Add pom.xml and open. Review the defaults, select Create model and wait for the palette.
3. From editor/ with dependencies installed, run the matching scenario.
   Supply the absolute host path to the same mounted project.

```sh
MODUX_IDE_TEST_PORT=9635 MODUX_IDE_TEST_PROJECT=/path/to/greetings \
  MODUX_IDE_CASE=greetings npm run e2e -- e2e/native.e2e.ts
```

Replace both occurrences of greetings with contacts for the directory example.
The tests use the Linux save shortcut. They check persisted catalog elements
after real gestures. They skip by default. From the project root run
`mvn modux:validate modux:generate` separately using the matching plugin build.
