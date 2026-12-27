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
    void commandCatalogueOnlyProposesThroughTokenExchange(@TempDir Path temp) throws Exception {
        Path fixture = Path.of("../generated-quality/baton-commands/model.yaml");
        Path model = Files.copy(fixture, temp.resolve("tickets.yaml"));
        Path out = temp.resolve("out");
        try {
            repository.loadFrom(model.toString());
            generate.handle(new GenerateCodeCommand("tickets", out.toString(), null, false));
            var yaml = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper();
            var catalogue = out.resolve("baton/catalogue");
            var api = yaml.readTree(catalogue.resolve("api-sales-for-assistant.yaml").toFile());
            assertThat(api.at("/auth/type").asText()).isEqualTo("TOKEN_EXCHANGE");
            var mcp = yaml.readTree(catalogue.resolve("mcp-sales-for-assistant.yaml").toFile());
            assertThat(mcp.at("/callerToken").asText()).isEqualTo("EXCHANGE");
            var operation = yaml.readTree(api.required("spec").asText()).required("paths").required("/v1/tickets/cancel/proposals").required("post");
            assertThat(operation.required("x-modux-intent").asText()).isEqualTo("COMMAND");
            assertThat(operation.required("responses").has("202")).isTrue();
            assertThat(api.toString()).contains("reviewPath", "PENDING_HUMAN_REVIEW", "/v1/tickets/cancel/proposals/delete").doesNotContain("Idempotency-Key", "X-Modux-Confirmation");
            assertThat(file(out, "BatonReviewSecurity.java")).contains("OAuth2AuthenticationToken", "JwtDecoder");
            assertThat(file(out, "V1__baseline.sql")).contains("modux_command_review");
        } finally {
            repository.loadFrom(Path.of("../sample/patterns/cqrs/model-driven-store.yaml").toAbsolutePath().toString());
        }
    }

    @Test
    void secondApprovalRequiresARealRoleAndACommand(@TempDir Path temp) throws Exception {
        Path model = temp.resolve("tickets.yaml");
        var fixture = Files.readString(Path.of("../generated-quality/baton-commands/model.yaml"));
        Path out = temp.resolve("out");
        try {
            for (var entry : java.util.List.of("approvalRoleId: absent\n  aiOperationType: COMMAND",
                    "approvalRoleId: staff\n  aiOperationType: QUERY")) {
                Files.writeString(model,fixture.replace("aiOperationType: COMMAND",entry));
                repository.loadFrom(model.toString());
                assertThatThrownBy(() -> generate.handle(new GenerateCodeCommand("tickets",out.toString(),null,false)))
                        .hasMessageContaining("approv");
            }
        } finally {
            repository.loadFrom(Path.of("../sample/patterns/cqrs/model-driven-store.yaml").toAbsolutePath().toString());
        }
    }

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
            // permissions kept by this system: there is no browser review, so no agent is offered the command
            assertThat(Files.walk(out).map(f -> f.getFileName().toString())).noneMatch(f -> f.contains("ReviewController") || f.equals("BatonReview.java"));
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
