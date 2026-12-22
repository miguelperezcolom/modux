# Episode 16 — How modux is built securely

Written 2026-12-22 on branch docs/secure-development-lifecycle (after 5bab1f7); corrected 2026-12-22 on main at 9725c499. **Final render held until the first release after 0.6.8** (owner/coordinator): none of this is in v0.6.8 — not the loopback bind or session token (#115), not SECURITY.md, the security workflows, the SBOM or the provenance — and the end card's docs page (`/reference/security/`) returns 404 until the docs publish with that release. Re-capture (`capture.sh`) and render then. Narration is generic on purpose: no row of
the threat model is put on screen.

| Claim | Source |
|---|---|
| Model is untrusted input; emitted as identifiers or escaped literals | `doc/…/reference/secure-development-lifecycle.md` Requirements |
| Generator binds 127.0.0.1; editor API needs a session token | same page, threat model rows 1–2 (`server.address=${MODUX_BIND_ADDRESS:127.0.0.1}`, `EditorApiGuard`) |
| Generated apps must not come out open | same page, Requirements |
| CodeQL + dependency review + Semgrep (static-analysis.yml) + Trivy config/fs per PR; Scorecard + ZAP weekly; SBOM + provenance from the next release (release.yml on main; v0.6.8 has neither) | `.github/workflows/*.yml` (captured in `real/workflows.txt`); same page, Verification and Release |
| Rules for coding agents | `AGENTS.md` § "Security considerations" |
| "Next" items, checked against main 2026-12-22: M8 ◐ (gate), M6 adversarial models, M7 fuzzing, M5 ◐ (image scan + cosign), incident runbook only as an outline in the canonical Mateu design doc | `docs/design/secure-development-lifecycle.md` |
