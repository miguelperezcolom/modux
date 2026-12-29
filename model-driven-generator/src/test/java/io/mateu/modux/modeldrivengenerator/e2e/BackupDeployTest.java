package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.BackupRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.yaml.snakeyaml.Yaml;

/** The copies of an environment: made, checked and put back, where the model says so. */
@SpringBootTest
class BackupDeployTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    private static DeploymentEntity deployment(String environments) throws Exception {
        return new ObjectMapper().readValue("{\"id\":\"" + DeploymentEntity.idFor("hola") + "\",\"environments\":[" + environments + "]}", DeploymentEntity.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void copies_are_made_checked_and_put_back_only_where_it_says_so(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        repository.save(deployment("""
                {"environment":"DEV","deployTarget":"KUBERNETES"},
                {"environment":"PROD","deployTarget":"KUBERNETES","kubernetesContext":"mine",
                 "backup":{"bucket":"acme-copies","endpoint":"https://fsn1.example.com","schedule":"0 */6 * * *","keepDays":14}}"""));

        generateCode.handle(new GenerateCodeCommand("hola", tmp.resolve("out").toString(), null, false));

        assertThat(Files.readString(tmp.resolve("out/deploy/k8s/dev.yaml"))).doesNotContain("backup-scripts");
        assertThat(tmp.resolve("out/deploy/backup-dev.sh")).doesNotExist();

        // it is YAML, and each job is where Kubernetes looks for it
        Map<String, Map<String, Object>> jobs = new HashMap<>();
        var prod = Files.readString(tmp.resolve("out/deploy/k8s/prod.yaml"));
        for (var doc : new Yaml().loadAll(prod)) {
            var element = (Map<String, Object>) doc;
            if ("ConfigMap".equals(element.get("kind")) && "backup-scripts".equals(at(element, "metadata", "name"))) {
                for (var file : ((Map<String, String>) element.get("data")).entrySet()) {
                    var at = Files.writeString(tmp.resolve(file.getKey()), file.getValue());
                    assertThat(new ProcessBuilder("sh", "-n", at.toString()).inheritIO().start().waitFor()).as(file.getKey()).isZero();
                }
            }
            if ("CronJob".equals(element.get("kind"))) jobs.put((String) ((Map<String, Object>) element.get("metadata")).get("name"), (Map<String, Object>) element.get("spec"));
        }
        assertThat(jobs).containsOnlyKeys("backup", "backup-check", "backup-list", "backup-restore", "backup-undo");
        assertThat(jobs.get("backup")).containsEntry("schedule", "0 */6 * * *").containsEntry("suspend", false);
        assertThat(jobs.get("backup-restore")).containsEntry("suspend", true);
        for (var job : jobs.values()) {
            var pod = (Map<String, Object>) at(job, "jobTemplate", "spec", "template", "spec");
            var containers = new ArrayList<>((List<Map<String, Object>>) pod.get("containers"));
            containers.addAll((List<Map<String, Object>>) pod.getOrDefault("initContainers", List.of()));
            assertThat(containers).allSatisfy(c -> assertThat(c).containsKeys("image", "command", "volumeMounts", "resources"));
        }
        assertThat(prod).contains("copies:acme-copies/", "/prod\"", "name: KEEP_DAYS, value: \"14\"", "-backup, key: secret-key");

        var script = tmp.resolve("out/deploy/backup-prod.sh");
        assertThat(script).isExecutable();
        assertThat(Files.readString(script)).contains("CONTEXT='mine'").doesNotContain("${services", "<#");
        assertThat(new ProcessBuilder("sh", "-n", script.toString()).inheritIO().start().waitFor()).isZero();
        assertThat(Files.readString(tmp.resolve("out/deploy/targets.json"))).contains("\"backupSecret\"");

        // each environment is drawn as its manifest installs it
        var pictures = Files.readString(tmp.resolve("out/docs/architecture.md"));
        assertThat(pictures).contains("## Containers", "### DEV", "### PROD", "Kubernetes: mine");
        assertThat(pictures.substring(pictures.indexOf("### DEV"), pictures.indexOf("### PROD"))).contains("PostgreSQL").doesNotContain("Backups");
        assertThat(pictures.substring(pictures.indexOf("### PROD"))).contains("Backups: acme-copies").doesNotContain("fsn1.example.com");
    }

    @Test
    @SuppressWarnings("unchecked")
    void what_the_model_says_stays_text_in_the_yaml(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        repository.save(deployment("""
                {"environment":"PROD","deployTarget":"KUBERNETES","kubernetesContext":"mine",
                 "backup":{"bucket":"b\\"}, {name: X, value: \\"y","folder":"f"}}"""));

        generateCode.handle(new GenerateCodeCommand("hola", tmp.resolve("out").toString(), null, false));

        var copies = 0;
        for (var doc : new Yaml().loadAll(Files.readString(tmp.resolve("out/deploy/k8s/prod.yaml")))) {
            var element = (Map<String, Object>) doc;
            if (!"CronJob".equals(element.get("kind"))) continue;
            var pod = (Map<String, Object>) at(element, "spec", "jobTemplate", "spec", "template", "spec");
            for (var key : List.of("containers", "initContainers")) for (var c : (List<Map<String, Object>>) pod.getOrDefault(key, List.of()))
                for (var e : (List<Map<String, Object>>) c.getOrDefault("env", List.of())) {
                    assertThat(e.get("name")).isNotEqualTo("X");
                    if ("TO".equals(e.get("name"))) {
                        assertThat((String) e.get("value")).isEqualTo("copies:b\"}, {name: X, value: \"y/f");
                        copies++;
                    }
                }
        }
        assertThat(copies).isPositive();
    }

    private static Object at(Object from, String... path) {
        for (var step : path) from = ((Map<?, ?>) from).get(step);
        return from;
    }

    @Test
    void what_would_leave_it_without_copies_is_said() throws Exception {
        assertThat(rules("""
                {"environment":"PROD","deployTarget":"KUBERNETES"},{"environment":"DEV","deployTarget":"KUBERNETES"}""")).containsExactly("backup-missing");
        assertThat(rules("""
                {"environment":"PROD","deployTarget":"KUBERNETES","backup":{"bucket":"b","endpoint":"https://s3.example.com"}}""")).isEmpty();
        assertThat(rules("""
                {"environment":"PROD","deployTarget":"DOCKER","backup":{"endpoint":"http://u:p@content-store:8333","schedule":"daily","keepDays":0}}"""))
                .containsExactly("backup-bucket", "backup-target", "backup-credentials", "backup-schedule", "backup-keep-days");
        assertThat(rules("""
                {"environment":"PROD","deployTarget":"KUBERNETES","backup":{"bucket":"b","endpoint":"http://content-store:8333"}}""")).containsExactly("backup-same-cluster");
    }

    private static List<String> rules(String environments) throws Exception {
        return BackupRules.check(List.of(deployment(environments))).stream().map(LintFinding::ruleId).toList();
    }
}
