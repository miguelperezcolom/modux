package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ContentSupport;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEnvironmentConfigEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The copies of an environment's data: that a production has them, and that they would really be made. */
public final class BackupRules {

    private static final String CRON = "(\\S+\\s+){4}\\S+";

    private BackupRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof DeploymentEntity deployment) || deployment.environments() == null) continue;
            for (var env : deployment.environments()) check(deployment, env, findings);
        }
        return findings;
    }

    private static void check(DeploymentEntity deployment, ProjectEnvironmentConfigEntity env, List<LintFinding> findings) {
        var backup = env.backup();
        var kubernetes = "KUBERNETES".equalsIgnoreCase(env.deployTarget())
                || blank(env.deployTarget()) && !blank(env.kubernetesContext());
        if (backup == null) {
            if (kubernetes && ContentSupport.isProduction(env.environment())) {
                say(findings, "backup-missing", LintSeverity.WARNING, deployment, env,
                        "its databases are on one volume and nobody copies them: if it is lost, so is everything. Say in its backup where the copies go.");
            }
            return;
        }
        if (!backup.usable()) say(findings, "backup-bucket", LintSeverity.ERROR, deployment, env, "its backup does not say in which bucket: no copy would be made.");
        if (!kubernetes) say(findings, "backup-target", LintSeverity.WARNING, deployment, env, "copies are only made on Kubernetes: here its backup has no effect.");
        if (backup.endpoint() != null && backup.endpoint().matches("[^/]*//[^/]*@.*")) {
            say(findings, "backup-credentials", LintSeverity.ERROR, deployment, env, "the endpoint of its backup carries a user or a password: keys go in the environment's secrets, never in the model.");
        }
        if (backup.endpoint() != null && backup.endpoint().matches("https?://[^./:@]+(:\\d+)?(/.*)?|.*\\.svc(\\.cluster\\.local)?([:/].*)?")) {
            say(findings, "backup-same-cluster", LintSeverity.WARNING, deployment, env, "its copies stay in the cluster they protect: if it is lost, so are they.");
        }
        for (var cron : new String[]{backup.schedule(), backup.checkSchedule()}) {
            if (!blank(cron) && !cron.trim().matches(CRON)) {
                say(findings, "backup-schedule", LintSeverity.ERROR, deployment, env, "'" + cron + "' is not a cron of five fields, such as 0 3 * * *.");
            }
        }
        if (backup.keepDays() != null && backup.keepDays() < 1) {
            say(findings, "backup-keep-days", LintSeverity.ERROR, deployment, env, "keepDays must be 1 or more.");
        }
    }

    private static void say(List<LintFinding> findings, String rule, LintSeverity severity, DeploymentEntity deployment,
            ProjectEnvironmentConfigEntity env, String what) {
        findings.add(new LintFinding(rule, severity, "Deployment", deployment.id(), deployment.id(), env.environment() + ": " + what));
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
