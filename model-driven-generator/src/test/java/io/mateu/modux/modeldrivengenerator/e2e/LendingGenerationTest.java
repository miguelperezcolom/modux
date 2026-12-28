package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lending something and getting it back, with nothing left to write: what is born with its own dates,
 * what is loaded because something already loaded refers to it, and a transition that depends on what
 * the caller says.
 */
@SpringBootTest
class LendingGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/lending.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired ModelLintService lint;

    @Test
    void lending_and_returning_leave_no_hook(@TempDir Path out) throws Exception {
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("tool-library", out.toString(), null, false));

        assertThat(read(out, "LendToolUseCase.java")).as("born with its own dates, and not returned yet")
                .contains("Loan.of(command.toolId(), command.memberId(), member.getUsername(),", "BusinessDate.today().plusDays(7), null, null)")
                .doesNotContain("steps.", "TODO");
        assertThat(read(out, "ReturnToolUseCase.java")).as("the loan says which tool and which member")
                .contains("String.valueOf(loan.getToolId())", "String.valueOf(loan.getMemberId())").doesNotContain("steps.", "TODO");
        assertThat(read(out, "Tool.java")).as("what the caller says decides where it goes; not said is not a yes")
                .contains("if (Boolean.TRUE.equals(input.broken())) {", "this.status = Status.BROKEN; } else { this.status = Status.AVAILABLE;");
        assertThat(read(out, "Tool.java")).as("a refusal is read by people")
                .contains("\"Cannot come back: the tool is \" + String.valueOf(stateBefore).toLowerCase(java.util.Locale.ROOT).replace('_', ' ')");
        assertThat(read(out, "TakeToolMemberOperation.java")).as("nobody said it: not a yes, and not a failure").contains("if (!(Boolean.TRUE.equals(context.upToDate())))");
        assertThat(read(out, "LoanIdOptionsSupplier.java")).as("three loans of the same member are told apart")
                .contains("row.toolId(), row.memberId(), row.username(), row.lentOn())").doesNotContain("getLabel");
        assertThat(read(out, "ToolIdOptionsSupplier.java")).as("a tool has a name").contains("queryService::getLabel");
        assertThat(read(out, "ToolDBQueryService.java")).as("its code says little to whoever chooses")
                .contains("SELECT CAST(col_code AS varchar), col_name FROM", "both(rs.getString(1), rs.getString(2))");
        assertThat(read(out, "LendToolPage.java")).as("a reference is called as what it refers to").contains("@Label(\"Tool\")", "@Label(\"Member\")");
        assertThat(read(out, "LoanRow.java")).contains("@Label(\"Tool\") String toolId");
        assertThat(read(out, "Home.java")).as("«Return» is a word of Java").contains("@io.mateu.uidl.annotations.Label(\"Return\") ReturnToolPage returnPage;");
    }

    @Test
    void a_guard_that_cannot_be_read_is_an_error(@TempDir Path dir) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(guards(dir, text)).isZero();
        assertThat(guards(dir, text.replace("input.broken", "somebody.says"))).isEqualTo(1);
    }

    private long guards(Path dir, String text) throws Exception {
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), text).toString());
        return lint.lint().stream().filter(f -> "transition-guard".equals(f.ruleId()) && f.severity().name().equals("ERROR")).count();
    }

    private static String read(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name)).findFirst().orElseThrow()).replaceAll("\\s+", " ").replace("( ", "(");
        }
    }
}
