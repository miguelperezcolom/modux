# Episode 17 — Reporting a vulnerability

| Claim | Source |
|---|---|
| Private reporting, no public issue; what to include; generated code in scope | `SECURITY.md` (captured in `real/`) |
| 72 h, CVSS, 7/30/90 days, CVE, credit | `SECURITY.md` |
| Private fix, neutral commits, advisory without recipe, CVE request | embargo procedure in `docs/design/secure-development-lifecycle.md` and `doc/…/reference/security.md` "How a vulnerability is handled" (same PR) |
| A template fix reaches you when you upgrade and regenerate | `doc/…/reference/generated-app-security.md` caution box |
| Only the latest release gets fixes | `SECURITY.md` "Supported versions" |

Corrected 2026-12-22 on main at 9725c499. The `where` command on screen now includes the `grep -v` that `capture.sh` runs.
Released vs main: private reporting works today (the repository setting and `SECURITY.md` on the default branch), but
`SECURITY.md` is not in v0.6.8 and the end card's page `/reference/security/` returns 404 until the docs publish with the
next release. **Final render held until the first release after 0.6.8**; re-run `capture.sh` then.
