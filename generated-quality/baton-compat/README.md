# Compare generated Baton offers

Run this check on two clean Modux outputs before publishing a candidate catalogue. Use the
last reviewed release as the baseline. Each argument is a **baton directory** containing
`catalogue/*.yaml` and `governance/contract.json` (contract version 1). Generate each
revision in an empty directory so stale manifests cannot influence the result.

## CI usage

Use Node.js 20.11 or later. Cache the pinned YAML dependency in the build image or
install it once during the dependency setup phase. With a populated npm cache, the
entire check can run offline.

```sh
cd generated-quality/baton-compat
npm ci --offline --ignore-scripts --no-audit --no-fund
npm test
node compare.mjs "$REVIEWED_OUTPUT/baton" "$CANDIDATE_OUTPUT/baton" > baton-changes.json
```

Propagate the comparator exit status and archive its single JSON report even on failure.
Keep the baseline outside the candidate's control. A first publication or removal of
all agents requires explicit review because there is no complete pair to compare.

| Exit | Meaning |
| --- | --- |
| 0 | No changes requiring review. Numeric API version increases are reported. |
| 1 | At least one blocking change. Review the report before accepting a new baseline. |
| 2 | Missing, malformed, unsupported or inconsistent input. Regenerate both sides. |

The report contains change types, agent IDs, optional use case IDs and a blocking flag.
It omits schemas, prompts, role names, credentials and parser diagnostics. No HTTP,
Baton, model provider or database connection is used.

## Review policy

- Match admitted operations by agent ID and use case ID. Adding a tool grant, removing
  a grant, admitting a previously withheld operation, adding a peer or granting retrieval
  access requires review.
- Compare each tool's HTTP method and path, operation ID, parameters, request, responses
  and transitively referenced local OpenAPI component schemas. A change requires a
  strictly higher numeric API version such as `v2` to `v3`. Switching labels, decreasing
  the version or editing only the OpenAPI document version cannot waive review.
- Role changes block in either direction. A version bump also cannot waive review of
  changed scopes, permission, intent, API identity, target URL or delegated authentication.
  Agent response schemas have no separate version field, so changes always block.
- Cross-check ALLOW decisions against the actual API tools, route versions, roles,
  exchange settings and agent-to-MCP links. Each generated offer must belong to one
  agent. Only local component references are supported.

The comparison is structural. It ignores object key order, operation summaries and the
order of roles and scopes. Schema array reordering can still trigger review. It does
not infer semantic compatibility, compare prompts, inspect live permissions or test
that a service enforces them. It does not evaluate changes to denied requests that
remain denied. Keep contract tests and authorization tests in the release pipeline.
