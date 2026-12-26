# CI notes

## Self-hosted runners (temporary, 2026-12)

For now the Linux CI jobs run on self-hosted Hetzner runners, because the account's GitHub-hosted
concurrency is saturated. One repository variable switches it, with no workflow edits:

- `SELF_HOSTED` = `true`: every job of CI, CodeQL, Workflow lint and Dependency review ask for `[self-hosted, hetzner]`.
- Unset (or anything else): everything is back on `ubuntu-latest`. **To switch back:**
  `gh variable delete SELF_HOSTED -R miguelperezcolom/modux`.

Never self-hosted, whatever the variable says: fork pull requests, the release workflow (publishing
secrets), ZAP (its container uses the host network) and Scorecard.

On a self-hosted runner `.github/actions/self-hosted-setup` (a no-op elsewhere) installs Maven and gives the
runner its own Maven repository, npm/pip caches, Playwright browsers and Docker client config; the `maven`
action follows setup-java as everywhere. Each runner also has its own network namespace and /tmp. The VM
setup lives in the ci-runners repository (`vm-tools.sh`, `runner-netns.sh`).
