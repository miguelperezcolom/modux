# Episode 22 · One HTTP contract on six runtimes

This episode demonstrates the experimental public POST profiles from [PR #255](https://github.com/miguelperezcolom/modux/pull/255). Its narrations use the series voices in English and Spanish. Both cuts show the same English visuals.

## Reproduce the recording

Install the tools in the [series guide](../../README.md) and the [portable sample](../../../../sample/portable/README.md). Install the generator and plugin from this checkout. From `media/video-series`, run

```sh
bash episodes/22-portable-http/capture.sh
node lib/episode.mjs episodes/22-portable-http
```

The capture runs the six-profile verifier, saves the PASS lines, then runs a separate Python service in a temporary project. The probe posts the same three requests to the service on loopback before and after the edit. The transcript pairs each request with the received status and response body. The probe copies both versions of the hook directly from disk. No developer project files are used as the model or as the implementation.

The model and verifier scenes reference the sample files directly. If their line numbers move, adjust the excerpt ranges in `episode.json` and check those scenes again. Output videos, subtitle tracks and the shared thumbnail go in `build/22-portable-http/`.
