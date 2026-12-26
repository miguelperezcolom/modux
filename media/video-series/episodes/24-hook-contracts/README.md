# Episode 24 · When a hook breaks its contract

English narration uses Kokoro `af_heart`. Spanish narration uses `ef_dora`. Both versions share one English picture and each has a timed SRT. The opening identifies this as experimental branch functionality.

## Reproduce the captures

Install the generator and plugin from the [portable response validation branch](https://github.com/miguelperezcolom/modux/pull/256) in the Maven repository used for this recording. Follow the [portable sample](../../../../sample/portable/README.md) for all six runtime toolchains and the [series setup](../../README.md) for voice and rendering dependencies. Run these commands in `media/video-series`.

```sh
episodes/24-hook-contracts/capture.sh
node lib/episode.mjs episodes/24-hook-contracts
```

The capture script generates a temporary FastAPI service, then restarts it with three versions of the same hook. Each time `greet.sh` sends the same request to an ephemeral loopback port. The script checks the exact body and status before proceeding. The final terminal shows the passing lines from the six live contract suites. A deliberately panicking Rust hook can print a diagnostic to stderr during this test.

Each code excerpt points at a captured file. Check the excerpt ranges in `episode.json` after regenerating if the templates change. Video files go in the ignored build directory.

## Description in English

Send the same request to a pending hook, an implementation that returns an extra field and a corrected implementation. See how the experimental portable services branch of modux handles each result and how the sample checks six runtimes.

## Descripción en español

Enviamos la misma petición a un servicio sin implementar, a una versión que devuelve un campo de más y a la versión corregida. Vemos cómo responde la rama experimental de servicios portables de modux y cómo se prueba en seis entornos.
