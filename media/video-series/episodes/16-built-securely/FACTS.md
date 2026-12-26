# Episode 16 — How modux is built securely

Written 2026-12-22 on branch docs/secure-development-lifecycle (after 5bab1f7). Narration is generic on purpose: no row of
the threat model is put on screen.

| Claim | Source |
|---|---|
| Model is untrusted input; emitted as identifiers or escaped literals | `doc/…/reference/secure-development-lifecycle.md` Requirements |
| Generator binds 127.0.0.1; editor API needs a session token | same page, threat model rows 1–2 (`server.address=${MODUX_BIND_ADDRESS:127.0.0.1}`, `EditorApiGuard`) |
| Generated apps must not come out open | same page, Requirements |
| CodeQL + dependency review per PR; Scorecard + ZAP weekly; SBOM + provenance per release | `.github/workflows/*.yml` (captured in `real/workflows.txt`); same page, Verification and Release |
| "Next" items | `docs/design/secure-development-lifecycle.md` (same PR) — PLANNED |
