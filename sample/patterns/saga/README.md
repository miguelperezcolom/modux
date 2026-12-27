# Local checkout compensation

The mixed checkout example generates a Spring saga with developer-owned step implementations.
Only the forward operations run on success. A compensation becomes eligible when its corresponding
forward hook returns normally. On a runtime exception, completed actions are undone in reverse
order with the original payload. A failed undo is attached to the original exception and the
remaining compensations are still attempted.

| Failure point | Compensation calls in order |
| --- | --- |
| Reserve inventory | None |
| Charge | Release inventory |
| Confirm order | Refund, release inventory |
| No failure | None |

The undo stack lives in memory inside the same transactional method. A database rollback can
discard local writes, including writes from compensation hooks. Use explicit idempotent hooks for
external effects. A hook that fails after a partial effect must handle its own recovery.
The local runner cannot recover from a process crash or a commit failure after the method returns.
The sample's persistence, retry and dead-letter settings do not supply those guarantees here.
Workflows delegated to EventConductor use a separate execution path.

Run the generator regression from the repository root with JDK 21.

```sh
mvn -B -f model-driven-generator test -Dtest=LocalSagaExecutionTest,OrchestrationsGenerationTest,SagaFusionTest
```

The test compiles the generated checkout and records calls using a test implementation of the step
interface. It does not call real payment or inventory providers.
