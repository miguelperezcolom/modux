package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ci.GeneratedCi;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The CI workflow of a generated project: actions pinned to a commit SHA, a read-only token, the
 * quality checks with the files they run with, and a check the model leaves out gone. Generation only.
 */
@SpringBootTest
class GeneratedCiWorkflowTest {

    static final Path STORE = Path.of("src/test/resources/examples/entradas").toAbsolutePath();
    static final Pattern USES = Pattern.compile("uses: ([^\\s]+)");

    static {
        System.setProperty("modux.model-file", STORE.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void the_workflow_is_pinned_least_privilege_and_runs_every_check() throws Exception {
        var store = Files.createTempDirectory("modux-ci-store");
        FileSystemUtils.copyRecursively(STORE, store);
        repository.loadFrom(store.toString());
        var out = Files.createTempDirectory("modux-ci");
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));

        var ci = Files.readString(out.resolve(".github/workflows/ci.yml"));
        assertTrue(ci.contains("\npermissions:\n  contents: read\n"), ci);
        var uses = USES.matcher(ci);
        var count = 0;
        while (uses.find()) {
            count++;
            assertTrue(uses.group(1).matches("[\\w./-]+@[0-9a-f]{40}"), "not pinned to a commit: " + uses.group(1));
        }
        assertTrue(count > 0, ci);
        assertTrue(ci.contains("persist-credentials: false"), ci);
        assertTrue(ci.contains("run: sh .modux/quality/check.sh contracts"), ci);
        assertTrue(ci.contains("check.sh breaking-changes \"origin/$BASE_REF\""), ci);
        assertTrue(ci.contains("run: sh .modux/quality/check.sh java architecture,static-analysis,sbom "), ci);
        assertTrue(ci.contains("zricethezav/gitleaks@sha256:"), ci);
        assertTrue(ci.contains("${{ github.base_ref }}"), ci);
        for (var e : GeneratedCi.FILES.entrySet()) {
            var resource = GeneratedCi.class.getResourceAsStream("/quality/" + e.getKey());
            assertEquals(new String(resource.readAllBytes()), Files.readString(out.resolve(e.getValue())), e.getValue());
        }
        assertTrue(Files.readString(out.resolve(".modux/generated-manifest.json")).contains(".modux/quality/check.sh"));
    }

    @Test
    void a_check_the_model_leaves_out_is_not_in_the_workflow() throws Exception {
        var store = Files.createTempDirectory("modux-ci-store");
        FileSystemUtils.copyRecursively(STORE, store);
        var deployment = store.resolve("deployments/deployment-entradas.yaml");
        Files.writeString(deployment, Files.readString(deployment)
                + "ciChecksOff:\n- \"secrets\"\n- \"static-analysis\"\n- \"breaking-changes\"\n");
        repository.loadFrom(store.toString());
        var out = Files.createTempDirectory("modux-ci-off");
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));

        var ci = Files.readString(out.resolve(".github/workflows/ci.yml"));
        assertFalse(ci.contains("gitleaks@"), ci);
        assertFalse(ci.contains("oasdiff"), ci);
        assertTrue(ci.contains("run: sh .modux/quality/check.sh contracts"), ci);
        assertTrue(ci.contains("run: sh .modux/quality/check.sh java architecture,sbom "), ci);
    }
}
