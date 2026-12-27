package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class BatonCommandGenerationTest {
    private static final Path SAMPLE = Path.of("../sample/access-orders/.modux").toAbsolutePath().normalize();
    @Autowired GenerateCodeUseCase generate;
    @Autowired CommonFileRepository repository;

    @Test
    void commandIsGuardedInsideTheExistingPermissionAndTransaction(@TempDir Path temp) throws Exception {
        Path model = temp.resolve("model");
        FileSystemUtils.copyRecursively(SAMPLE, model);
        Path path = model.resolve("useCases/uc-cancel-order.yaml");
        String command = Files.readString(path) + "aiOperationType: COMMAND\n";
        Path out = temp.resolve("out");
        try {
            Files.writeString(path, command);
            repository.loadFrom(model.toString());
            generate.handle(new GenerateCodeCommand("shop", out.toString(), null, false));
            assertThat(file(out, "CancelOrderUseCase.java"))
                    .contains("orders:orders.cancel", "@Transactional", "batonCommands.require(\"uc-cancel-order\", \"v1\", command)");
            assertThat(file(out, "V1__baseline.sql")).contains("modux_command_receipt", "approval_hash", "intent_hash");
            assertThat(file(out, "BatonCommandGuard.java")).contains("JwtAuthenticationToken", "authorizeAndLock", "Idempotency-Key", "X-Modux-Confirmation");
            assertThat(file(out, "BatonCommandGuardTest.java")).contains("twoWorkersShareOneExecution");
            Files.writeString(path, command + "publicAccess: true\n");
            repository.loadFrom(model.toString());
            assertThatThrownBy(() -> generate.handle(new GenerateCodeCommand("shop", out.toString(), null, false)))
                    .hasMessageContaining("AI command requires");
        } finally {
            repository.loadFrom(Path.of("../sample/patterns/cqrs/model-driven-store.yaml").toAbsolutePath().toString());
        }
    }

    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow());
        }
    }
}
