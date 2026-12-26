name: CI

# Written by Modux on every generation. Each action is pinned to a commit SHA, each downloaded tool to
# its SHA-256, and the token only reads. The checks run from .modux/quality/check.sh, which also runs
# locally. To leave a check out, list its id in the model's deployment (ciChecksOff). The checks:
# ${ci.ids}. The build and the tests always run.

on:
  push:
    branches: [ main, master ]
  pull_request:

permissions:
  contents: read

concurrency:
  group: ${r"${{ github.workflow }}-${{ github.event.pull_request.number || github.ref }}"}
  cancel-in-progress: ${r"${{ github.event_name == 'pull_request' }}"}

jobs:
  build:
    name: Build and test
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - uses: actions/checkout@fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 # v5.1.0
        with:
          persist-credentials: false
      - name: Set up JDK
        uses: actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961 # v5.7.0
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
<#list projectDirs as dir>
      - name: Build and test ${dir}
        run: mvn -B -ntp -f ${dir}/pom.xml verify
</#list>
<#if ci.contracts || ci.breakingChanges>

  contracts:
    name: API contracts
    runs-on: ubuntu-latest
    timeout-minutes: 15
<#if ci.breakingChanges>
    env:
      OASDIFF_VERSION: 1.46.0
      OASDIFF_SHA256: f426537c8798109d096d2b72e63b02bfcc1de03f3b732c215032b872f76b39c9
</#if>
    steps:
      - uses: actions/checkout@fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 # v5.1.0
        with:
          persist-credentials: false
<#if ci.breakingChanges>
          fetch-depth: 0
</#if>
<#if ci.contracts>
      - uses: actions/setup-node@a0853c24544627f65ddf259abe73b1d18a591444 # v5.0.0
        with:
          node-version: "22.23"
      - name: Spectral (OpenAPI, AsyncAPI, OWASP API Security Top 10)
        run: sh .modux/quality/check.sh contracts
</#if>
<#if ci.breakingChanges>
      - name: oasdiff (breaking changes against the target branch)
        if: github.event_name == 'pull_request'
        env:
          BASE_REF: ${r"${{ github.base_ref }}"}
        run: |
          curl --proto '=https' --tlsv1.2 -fsSL --retry 5 -o "$RUNNER_TEMP/oasdiff.tar.gz" \
            "https://github.com/oasdiff/oasdiff/releases/download/v${r"${OASDIFF_VERSION}"}/oasdiff_${r"${OASDIFF_VERSION}"}_linux_amd64.tar.gz"
          echo "$OASDIFF_SHA256  $RUNNER_TEMP/oasdiff.tar.gz" | sha256sum -c -
          tar -xzf "$RUNNER_TEMP/oasdiff.tar.gz" -C "$RUNNER_TEMP" oasdiff
          PATH="$RUNNER_TEMP:$PATH" sh .modux/quality/check.sh breaking-changes "origin/$BASE_REF"
</#if>
      - name: Reports
        if: always()
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: contracts
          path: target/quality/
          if-no-files-found: ignore
          retention-days: 14
</#if>
<#if ci.javaChecks?has_content>

  java-quality:
    name: Architecture, static analysis and SBOM
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - uses: actions/checkout@fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 # v5.1.0
        with:
          persist-credentials: false
      - name: Set up JDK
        uses: actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961 # v5.7.0
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: ${ci.javaChecksTitle}
        run: sh .modux/quality/check.sh java ${ci.javaChecks}<#list projectDirs as dir> ${dir}</#list>
      - name: Reports
        if: always()
        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2
        with:
          name: java-quality
          path: |
            target/quality/
            **/target/spotbugsXml.xml
            **/target/checkstyle-result.xml
          if-no-files-found: ignore
          retention-days: 14
</#if>
<#if ci.secrets>

  secrets:
    name: Secrets (gitleaks)
    runs-on: ubuntu-latest
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 # v5.1.0
        with:
          persist-credentials: false
          fetch-depth: 0
      - name: gitleaks (the whole history; allow-list in .gitleaks.toml)
        run: |
          docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:/repo" \
            zricethezav/gitleaks@sha256:cdbb7c955abce02001a9f6c9f602fb195b7fadc1e812065883f695d1eeaba854 \
            git /repo --config /repo/.gitleaks.toml --no-banner --redact --exit-code 1
</#if>
