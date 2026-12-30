package example;

import io.mateu.workflow.application.out.EmbeddedTaskExecutor;
import io.mateu.workflow.application.out.ProcessRepository;
import io.mateu.workflow.application.out.StepExecutionRepository;
import io.mateu.workflow.application.usecases.process.create.CreateProcessCommand;
import io.mateu.workflow.application.usecases.process.create.CreateProcessUseCase;
import io.mateu.workflow.application.usecases.stepexecution.update.UpdateStepExecutionCommand;
import io.mateu.workflow.application.usecases.stepexecution.update.UpdateStepExecutionUseCase;
import io.mateu.workflow.autoconfigure.WorkflowEmbeddedApplication;
import io.mateu.workflow.domain.aggregates.ProcessStatus;
import io.mateu.workflow.domain.aggregates.StepExecutionStatus;
import io.mateu.workflow.infra.out.persistence.OutboxMessageEntityRepository;
import io.mateu.workflow.infra.out.persistence.OutboxMessageStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

@WorkflowEmbeddedApplication
@AutoConfigurationPackage(basePackages = "io.mateu.workflow")
public class Flow {
    // Synthetic participants. One order reserves one item and invoices 240 cents.
    // The effect and its unique receipt are the same row, committed before reporting to the engine.
    @Bean
    EmbeddedTaskExecutor worker(ObjectProvider<UpdateStepExecutionUseCase> updates, JdbcTemplate jdbc) {
        return request -> {
            String step = request.stepId();
            if ("approval".equals(step)) {
                jdbc.update("""
                        INSERT INTO payment_requests (command_id, task_id, attempt, invocation)
                        VALUES (?, ?, ?, ?) ON CONFLICT (command_id) DO NOTHING
                        """, request.processId(), request.taskExecutionId(), request.attempt(), request.invocationId());
                return;
            }
            int items = switch (step) {
                case "hold" -> 1;
                case "hold-compensation" -> -1;
                case "invoice", "invoice-compensation" -> 0;
                default -> throw new IllegalStateException("Unknown task " + step);
            };
            int cents = switch (step) {
                case "invoice" -> 240;
                case "invoice-compensation" -> -240;
                default -> 0;
            };
            jdbc.update("""
                    INSERT INTO participant_effects (command_id, action, items, cents)
                    VALUES (?, ?, ?, ?) ON CONFLICT (command_id, action) DO NOTHING
                    """, request.processId(), step, items, cents);
            updates.getObject().handle(new UpdateStepExecutionCommand(
                    request.taskExecutionId(), List.of(), "Applied", StepExecutionStatus.COMPLETED,
                    false, request.attempt(), request.invocationId(), false, null));
        };
    }

    private static void await(String key, BooleanSupplier ready) throws InterruptedException {
        long started = System.nanoTime();
        while (!ready.getAsBoolean()) {
            if (System.nanoTime() - started > Duration.ofSeconds(45).toNanos()) {
                throw new IllegalStateException("Workflow did not reach the expected state for " + key);
            }
            Thread.sleep(100);
        }
    }

    public static void main(String[] args) throws Exception {
        try (var app = SpringApplication.run(Flow.class,
                "--spring.main.web-application-type=none",
                "--spring.main.banner-mode=off",
                "--logging.level.root=WARN",
                "--spring.jpa.hibernate.ddl-auto=validate",
                "--workflow.persistence=jpa",
                "--workflow.mode=embedded")) {
            var processes = app.getBean(ProcessRepository.class);
            var steps = app.getBean(StepExecutionRepository.class);
            var jdbc = app.getBean(JdbcTemplate.class);
            var start = app.getBean(CreateProcessUseCase.class);
            var update = app.getBean(UpdateStepExecutionUseCase.class);
            var results = new ArrayList<String>();
            var keys = Arrays.copyOfRange(args, 1, args.length);
            for (String id : keys) {
                if (!id.matches("order-[0-9]+")) throw new IllegalArgumentException();
                var create = new CreateProcessCommand(id, "reserve-order", id, List.of(), null);
                if (args[0].equals("start")) {
                    start.handle(create);
                    await(id, () -> jdbc.queryForObject(
                            "SELECT count(*) FROM payment_requests WHERE command_id = ?", Integer.class, id) == 1);
                } else if (args[0].equals("resume")) {
                    // Replay the original delivery after the process has survived a complete JVM restart.
                    if (processes.findById(id).orElseThrow().getStatus() != ProcessStatus.RUNNING)
                        throw new IllegalStateException("Lost pending process");
                    start.handle(create);
                } else {
                    throw new IllegalArgumentException();
                }
                var pending = steps.findByProcessId(id).stream().filter(s -> "approval".equals(s.getStepId()))
                        .findFirst().orElseThrow();
                if (pending.getStatus() != StepExecutionStatus.PENDING)
                    throw new IllegalStateException("Missing pending payment");
                if (args[0].equals("start")) continue;
                // Only an explicit participant answer can release the pending task.
                var decision = jdbc.queryForObject(
                        "SELECT approved FROM payment_requests WHERE command_id = ?", Boolean.class, id);
                if (decision == null) throw new IllegalStateException("Payment still pending");
                boolean accept = decision;
                var reply = jdbc.queryForObject("""
                        SELECT task_id, attempt, invocation FROM payment_requests WHERE command_id = ?
                        """, (row, n) -> new UpdateStepExecutionCommand(row.getString(1), List.of(),
                        accept ? "Authorized" : "Declined",
                        accept ? StepExecutionStatus.COMPLETED : StepExecutionStatus.ERROR,
                        !accept, row.getObject(2, Integer.class), row.getString(3), false, null), id);
                if (!pending.id().equals(reply.stepId())) throw new IllegalStateException("Changed task identity");
                update.handle(reply);
                ProcessStatus expected = accept ? ProcessStatus.COMPLETED : ProcessStatus.COMPENSATED;
                await(id, () -> processes.findById(id).orElseThrow().getStatus() == expected);
                if (processes.findAllByBusinessKey(id).size() != 1)
                    throw new IllegalStateException("Duplicate process");
                results.add(id + " " + expected);
            }
            // The process may already be terminal while its last notification is still in flight.
            var outbox = app.getBean(OutboxMessageEntityRepository.class);
            await("outbox drain", () -> outbox.countByStatus(OutboxMessageStatus.Pending.name()) == 0);
            if (outbox.countByStatus(OutboxMessageStatus.Error.name()) != 0)
                throw new IllegalStateException("EventConductor parked an undeliverable message");
            Files.write(Path.of("outcomes.txt"), results);
        }
    }
}
