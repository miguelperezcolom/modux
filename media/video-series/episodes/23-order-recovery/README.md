# Episode 23 · Eight requests, one order

**English.** What happens when two servers receive the same order at once?
Follow the experimental FastAPI and Fastify sample through a failed write,
concurrent retries, a restart and duplicate event delivery. Both services
call the same sample-owned PostgreSQL function. The consumer reads the
outbox locally.

**Español · Ocho peticiones, un pedido.** ¿Qué ocurre si dos servidores
reciben el mismo pedido a la vez? El ejemplo experimental de FastAPI y
Fastify muestra un fallo de escritura, reintentos simultáneos, un reinicio
y la entrega repetida de eventos. Los dos servicios llaman a la misma
función de PostgreSQL, incluida en el ejemplo. El consumidor lee la tabla
de salida localmente.

## Reproduce

Install the generator and plugin following the [orders sample](../../../../sample/portable/orders/README.md).
Prepare the [series tools](../../README.md), then run from `media/video-series` with
Python 3.12, Node 24 and a local Docker daemon.

```sh
episodes/23-order-recovery/capture.sh
node lib/episode.mjs episodes/23-order-recovery
```

The capture filters the four passing checks from a fresh run of the sample.
The video reads all other excerpts directly from source. Check the line ranges
when the sample changes. English and Spanish share the same picture. Each
version has its own Kokoro voice and external subtitles.
