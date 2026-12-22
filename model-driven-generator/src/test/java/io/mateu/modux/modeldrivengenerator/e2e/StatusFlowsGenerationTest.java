package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * X-16: a transition's guard is generated (several transitions of one operation from one state,
 * the first whose guard holds wins, 409 when none does). X-15: the states and the allowed moves
 * come from code tables, the state's attributes are readable in rules, and one operation changes
 * to any state the flow allows.
 */
@SpringBootTest
class StatusFlowsGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/status-flows.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void guardsAndFlowsAreGenerated(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("shop", output.toString(), null, false));

        var order = flat(read(output, "Order.java"));
        assertThat(order).contains(
                // X-16: guarded targets, in order, refused when none holds
                "case \"NEW\" -> { if ((this.paid == null || this.total == null || this.paid.compareTo(this.total) >= 0)) { // guard: paid >= total",
                "this.status = \"CONFIRMED\";",
                "} else if ((this.paid == null || this.paid.compareTo(new java.math.BigDecimal(\"0\")) > 0)) { // guard: paid > 0",
                "this.status = \"ON_HOLD\";",
                "BusinessRuleException.conflict(\"Cannot confirm in state NEW (requires paid in full, or partly paid)\")",
                // a state's attribute in a guard and in an invariant
                "if (OrderStatusFlow.flag(this.status, \"allowShipping\")) {",
                "!(OrderStatusFlow.flag(this.status, \"reservesStock\"))",
                // X-15: every change must be an allowed move, the state must be one of the table's
                "var flowFrom = this.status;", "checkFlow(flowFrom);",
                "!OrderStatusFlow.allowed(from, to)",
                "!OrderStatusFlow.isState(this.status)",
                // the generic change
                "this.status = input.target() == null ? null : String.valueOf(input.target()).trim();");

        var tables = flat(read(output, "OrderStatusFlowTables.java"));
        assertThat(tables).contains("from order_status_entity where col_code = ?",
                "from order_flow_entity where col_from_state = ? and col_to_state = ?",
                "case \"allowShipping\" ->", "rs.getObject(1, Boolean.class)");
        assertThat(flat(read(output, "OrderStatusFlow.java"))).contains("public static boolean flag(String state, String name)");
        assertThat(flat(read(output, "DefaultChangeStatusOrderOperation.java")))
                .contains("The aggregate moves to the state the input names")
                .doesNotContain("UnsupportedOperationException");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".").replace("< ", "<");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
