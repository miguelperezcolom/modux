# Episode 19 — What security your generated app gets

Aligned with `doc/…/reference/generated-app-security.md` (same PR): same statuses, same "not certified, under review"
wording. Nothing from the private review is named; the narration says only that the first review is still open.

| Claim | Source |
|---|---|
| ASVS L1 default, L2 opt-in, not certified | generated-app-security.md intro + caution box |
| Roles checked in the backend only when the use case declares them | `templates/usecase.ftl:138-139` (`<#if usecase.allowedRoles?has_content>` → `@PreAuthorize("hasAnyRole(…)")`); in v0.6.8 too |
| Row-level scope pushed into SQL as bound parameters — **on main only** (#155, after v0.6.8) | `templates/dbqueryservice.ftl:342-357` (`scopeCondition`); `git show v0.6.8:…/dbqueryservice.ftl` has no `scopeCondition` |
| SQL parameterised; identifiers from the model | generated-app-security.md V1 |
| OIDC public client with PKCE S256, specific redirect URIs | `templates/keycloak-realm.ftl:56-58`; in v0.6.8 too |
| Generated CI builds and tests; scanners, pinned actions, SBOM planned | `templates/ci-workflow.ftl:1-21`; generated-app-security.md "The generated CI and supply chain" |
| Provided / Under review / Planned items | generated-app-security.md tables (API9 provided, V11 partial, most Under review, V14/V15 planned) |
| Still your job list | generated-app-security.md "What stays your job" |

**Final render held until the first release after 0.6.8** (row-level scope is unreleased, and the end card's page `/reference/generated-app-security/` returns 404 until the docs publish with that release). Corrected 2026-12-22 on main at 9725c499.

Re-record when the review closes and the statuses change, or when the generated CI gets scanners.
