package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiMenuItemEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Who may read what: a role's {@code allowedQueryServiceIds} is a security declaration, and the
 * generator either enforces it or the model does not pass. A query a role restricts must say which
 * rows it answers with — the model its operations return, or being an aggregate's own CRUD query —
 * so that every screen showing those rows asks for the same roles; one that does not is an error.
 * Where some queries are restricted and others are not, the open ones are pointed out: any signed-in
 * user can read them. A workflow's person task with no role is offered to every signed-in user.
 */
final class QueryAccessRules {

    private QueryAccessRules() {}

    static List<LintRule> all() {
        return List.of(new RestrictedQueryUnenforceable(), new UnrestrictedQueries(), new WorkflowTaskRole());
    }

    /** The queries some role restricts. */
    static Set<String> restricted(ModelSnapshot m) {
        var ids = new HashSet<String>();
        for (RoleEntity r : m.roles()) {
            if (r.allowedQueryServiceIds() != null) ids.addAll(r.allowedQueryServiceIds());
        }
        return ids;
    }

    /** Whether the query is an aggregate's own CRUD query (qs-crud-&lt;id&gt;, or what its CRUD API lists with). */
    static boolean crudQueryOfAnAggregate(ModelSnapshot m, QueryServiceEntity qs) {
        for (AggregateEntity a : m.aggregates()) {
            if (qs.id().equals("qs-crud-" + a.id())) return true;
        }
        return m.apis().stream().anyMatch(api -> api.id() != null && api.id().startsWith("api-crud-") && api.operations() != null
                && api.operations().stream().anyMatch(op -> "GET".equalsIgnoreCase(op.httpMethod()) && qs.id().equals(op.targetQueryServiceId())));
    }

    static final class RestrictedQueryUnenforceable implements LintRule {
        public String id() { return "restricted-query-rows"; }
        public String description() { return "A query a role restricts must say which rows it answers with"; }
        public List<LintFinding> apply(ModelSnapshot m) {
            var findings = new ArrayList<LintFinding>();
            var restricted = restricted(m);
            for (QueryServiceEntity qs : m.queryServices()) {
                if (!restricted.contains(qs.id()) || crudQueryOfAnAggregate(m, qs) || qs.operations() == null) continue;
                var untied = qs.operations().stream()
                        .filter(op -> op.outputModelId() == null || op.outputModelId().isBlank())
                        .map(op -> op.name() != null ? op.name() : op.id()).toList();
                if (!untied.isEmpty()) {
                    findings.add(new LintFinding(id(), LintSeverity.ERROR, "QueryService", qs.id(), qs.name(),
                            "A role restricts this query, but its operation(s) " + untied + " do not say which model they"
                                    + " return (outputModelId): the screens that show those rows could not ask for the same"
                                    + " roles. Give each operation its output model."));
                }
            }
            return findings;
        }
    }

    static final class UnrestrictedQueries implements LintRule {
        public String id() { return "unrestricted-query"; }
        public String description() { return "Where some queries are restricted, the open ones are read by any signed-in user"; }
        public List<LintFinding> apply(ModelSnapshot m) {
            var findings = new ArrayList<LintFinding>();
            var restricted = restricted(m);
            if (restricted.isEmpty()) return findings;
            for (QueryServiceEntity qs : m.queryServices()) {
                if (restricted.contains(qs.id())) continue;
                findings.add(new LintFinding(id(), LintSeverity.WARNING, "QueryService", qs.id(), qs.name(),
                        "Other queries are restricted to roles, but no role restricts this one: any signed-in user can"
                                + " read it" + (crudQueryOfAnAggregate(m, qs) ? ", and the rows of its aggregate's screens" : "")
                                + ". Grant it to the roles that should read it (allowedQueryServiceIds)."));
            }
            var shown = new HashSet<String>();
            m.uiAdapters().forEach(ui -> collectAggregates(ui.menuItems(), shown));
            for (AggregateEntity a : m.aggregates()) {
                if (!shown.contains(a.id())) continue;
                // no query answers with its rows: nothing a role could restrict (one that does is reported above)
                var hasQuery = m.queryServices().stream().anyMatch(qs -> qs.id().equals("qs-crud-" + a.id())
                        || a.modelId() != null && qs.operations() != null
                        && qs.operations().stream().anyMatch(op -> a.modelId().equals(op.outputModelId())));
                if (!hasQuery) {
                    findings.add(new LintFinding(id(), LintSeverity.WARNING, "Aggregate", a.id(), a.name(),
                            "Other queries are restricted to roles, but no query answers with this aggregate's rows: its"
                                    + " screens are read by any signed-in user. Restrict a query that returns its model."));
                }
            }
            return findings;
        }

        private static void collectAggregates(List<UiMenuItemEntity> items, Set<String> into) {
            if (items == null) return;
            for (var it : items) {
                if (it.aggregateId() != null && !it.aggregateId().isBlank()) into.add(it.aggregateId());
                collectAggregates(it.children(), into);
            }
        }
    }

    static final class WorkflowTaskRole implements LintRule {
        public String id() { return "workflow-task-role"; }
        public String description() { return "In a system with roles, a person task names the role it is for"; }
        public List<LintFinding> apply(ModelSnapshot m) {
            var findings = new ArrayList<LintFinding>();
            if (m.roles().isEmpty()) return findings;
            for (var w : m.workflows()) {
                if (w.steps() == null) continue;
                for (var s : w.steps()) {
                    if ("USER_TASK".equals(s.type()) && (s.roleId() == null || s.roleId().isBlank())) {
                        findings.add(new LintFinding(id(), LintSeverity.WARNING, "Workflow", w.id(), w.name(),
                                "Person task '" + s.name() + "' names no role: the engine offers it to every signed-in"
                                        + " user, and no form is generated for it. Give it the role it is for."));
                    }
                }
            }
            return findings;
        }
    }
}
