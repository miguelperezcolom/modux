# Episode 19 — What security your generated app gets

Aligned with `doc/…/reference/generated-app-security.md` (same PR): same statuses, same "not certified, under review"
wording. Nothing from the private review is named; the narration says only that the first review is still open.

| Claim | Source |
|---|---|
| ASVS L1 default, L2 opt-in, not certified | generated-app-security.md intro + caution box |
| Roles per use case checked in the backend | `templates/usecase.ftl:139` (`@PreAuthorize("hasAnyRole(…)")`) |
| Row-level scope pushed into SQL as bound parameters | `templates/dbqueryservice.ftl:342-357` (`scopeCondition`) |
| SQL parameterised; identifiers from the model | generated-app-security.md V1 |
| OIDC public client with PKCE S256, specific redirect URIs | `templates/keycloak-realm.ftl:56-58` |
| Generated CI builds and tests; scanners, pinned actions, SBOM planned | `templates/ci-workflow.ftl:1-21`; generated-app-security.md "The generated CI and supply chain" |
| Provided / Under review / Planned items | generated-app-security.md tables (API9 provided, V11 partial, most Under review, V14/V15 planned) |
| Still your job list | generated-app-security.md "What stays your job" |

Re-record when the review closes and the statuses change, or when the generated CI gets scanners.
