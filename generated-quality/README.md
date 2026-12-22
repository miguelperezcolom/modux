# generated-quality

Checks that run on what Modux **generates**, not on Modux. Modux's CI generates every versioned example
(`sample/hla-booking`, `sample/patterns/*`) with the generator of the pull request and runs standard tools
on the result (`.github/workflows/generated-quality.yml`). The plan behind it is §3.7 of
`docs/design/ipaas-idp-plan.md`; what users get is described in the documentation page
*Security of generated applications*.

A finding is fixed in the generator (a template, or the code that builds the contracts), never in the
output and never with a suppression in generated code. A rule that does not apply is turned off in the
ruleset, with its reason next to it.

| Script | What it checks | Gate |
|---|---|---|
| `generate-samples.sh [OUT]` | Generates the examples into `OUT` (default `target/generated-samples`) | — |
| `lint-contracts.sh [OUT]` | Spectral on every generated OpenAPI and AsyncAPI with `spectral/modux.spectral.yaml` (`spectral:oas`, `spectral:asyncapi`, OWASP API Security Top 10 2023, modux's rules); then a contract that breaks the ruleset on purpose (`spectral/fixtures/`) must fail | errors fail; warnings are listed |
| `oasdiff-check.sh [WORK]` | Generates the ipaas example and two edited versions of its model: a compatible edit must pass `oasdiff breaking`, a breaking one must be reported | both outcomes |
| `client-roundtrip.sh [OUT]` | OpenAPI Generator writes a Java client from each generated OpenAPI, and Maven compiles it | any failure |

## Run it locally

```sh
mvn -f model-driven-generator/pom.xml package -DskipTests -Djacoco.skip=true
generated-quality/generate-samples.sh
(cd generated-quality && npm ci --ignore-scripts)
generated-quality/lint-contracts.sh
OASDIFF=/path/to/oasdiff generated-quality/oasdiff-check.sh
generated-quality/client-roundtrip.sh
```

The tool versions are pinned: Spectral and its rulesets in `package-lock.json`, oasdiff (version and
SHA-256) in the workflow, OpenAPI Generator in `client-roundtrip.sh`.

## The Spectral ruleset

`spectral/modux.spectral.yaml` explains each rule it changes. In short:

- **Errors** mean the contract is wrong, or the generator left out something it knows: security per
  operation (`[{}]` when the model makes it public), the 401 and 403 of an operation with roles, error
  bodies, length limits on strings, integer formats and ranges, plain-HTTP servers.
- **Warnings** depend on the model: a service without an owner (no contact), without URLs (no servers),
  a model without an identity provider (the development login is HTTP Basic), a use case without roles
  (public).
- **Off**, with the reason: licences, string patterns for free text, and rate limits and CORS, which the
  generated services do not provide yet.
