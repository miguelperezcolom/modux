package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.aggregate.vo.AggregatePersistenceType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Locally managed permissions: a project that asks for them has to say everything they need, and
 * everything it exposes has to ask for one. What says nothing is refused here, and the generated code
 * refuses it too: a permission that is missing never means «anybody».
 */
public final class AuthorizationRules {

    private AuthorizationRules() {
    }

    public static List<LintFinding> check(Collection<?> elements, Path modelDir) {
        var findings = new ArrayList<LintFinding>();
        var contexts = all(elements, BoundedContextEntity.class);
        var permissions = PermissionModel.of(contexts);
        var local = all(elements, ProjectEntity.class).stream().filter(p -> p.authorization() != null && p.authorization().local()).toList();
        catalog(contexts, findings);
        var roles = all(elements, RoleEntity.class);
        for (var uc : all(elements, UseCaseEntity.class)) {
            if (uc.approvalRoleId() == null) continue;
            if (uc.aiOperationType() != UseCaseEntity.AiOperationType.COMMAND || !uc.exposedAsRest()
                    || uc.publicAccess() || uc.approvalRoleId().isBlank()
                    || roles.stream().noneMatch(r -> !r.anonymous() && uc.approvalRoleId().equals(r.id())
                    && (uc.projectId() == null || r.projectId() == null || uc.projectId().equals(r.projectId())))) {
                findings.add(finding("independent-approval", LintSeverity.ERROR, uc,
                        "Second approval requires a private REST command and an authenticated role in this project."));
            }
        }
        if (local.isEmpty()) {
            for (var a : all(elements, AggregateEntity.class)) {
                if (!guarded(a).isEmpty()) findings.add(finding("field-permission", LintSeverity.ERROR, a,
                        "Fields that ask for a permission need locally managed permissions (LOCAL_PERMISSIONS): without them everybody would see them."));
            }
            if (!permissions.byContext().isEmpty()) {
                all(elements, ProjectEntity.class).stream().findFirst().ifPresent(p -> findings.add(finding("permissions-unused", LintSeverity.WARNING, p,
                        "The model declares permissions and the project goes by the identity provider's roles: nothing asks for them."
                                + " Set the authorization mode to LOCAL_PERMISSIONS, or remove them.")));
            }
            return findings;
        }
        for (var project : local) {
            configuration(project, elements, findings);
            lock(project, permissions, modelDir, findings);
        }
        policies(elements, permissions, findings);
        fields(elements, permissions, findings);
        unsupported(local.getFirst(), elements, findings);
        return findings;
    }

    // ─── What the project says ─────────────────────────────────────────────────

    private static void configuration(ProjectEntity project, Collection<?> elements, List<LintFinding> findings) {
        var a = project.authorization();
        var missing = new ArrayList<String>();
        var idp = all(elements, IdentityProviderEntity.class).stream().filter(i -> i.id().equals(a.identityProviderId())).findFirst().orElse(null);
        if (idp == null) missing.add("the identity provider that authenticates people (identityProviderId)");
        else if (blank(idp.issuer())) missing.add("the issuer of " + idp.name());
        else if (!url(idp.issuer())) findings.add(finding("local-permissions-url", LintSeverity.ERROR, idp, "Its issuer is not an http(s) URL."));
        if (blank(a.accessServiceId()) && blank(a.accessServiceUrl())) missing.add("the Access service: one of the model (accessServiceId) or one already deployed (accessServiceUrl)");
        if (blank(a.tokenIssuer())) missing.add("the issuer of the internal tokens (tokenIssuer)");
        if (blank(a.externalAudience()) && blank(a.externalGatewayJwksUrl())) missing.add("the audience the provider's tokens carry (externalAudience)");
        if (!missing.isEmpty()) {
            findings.add(finding("local-permissions-incomplete", LintSeverity.ERROR, project, "Locally managed permissions need " + String.join("; ", missing) + "."));
        }
        if (!blank(a.accessServiceId()) && !blank(a.accessServiceUrl())) {
            findings.add(finding("local-permissions-incomplete", LintSeverity.ERROR, project, "The Access service is one of the model or one already deployed, not both."));
        }
        if (Boolean.TRUE.equals(a.secondFactor()) && blank(a.accessServiceId())) {
            findings.add(finding("second-factor-elsewhere", LintSeverity.WARNING, project,
                    "secondFactor does nothing here: people sign in at the realm of the Access service, so it is said in the project that has that service (accessServiceId)."));
        }
        if (!blank(a.accessServiceId()) && all(elements, ServiceEntity.class).stream().noneMatch(s -> s.id().equals(a.accessServiceId()))) {
            findings.add(finding("local-permissions-incomplete", LintSeverity.ERROR, project, "accessServiceId names no service of the model."));
        }
        for (var url : java.util.Arrays.asList(a.accessServiceUrl(), a.administrationUrl(), a.externalGatewayJwksUrl())) {
            var ownApp = url != null && url.equals(a.administrationUrl()) && url.trim().matches("/[a-z][a-z0-9-]*"); // mounted on this gateway
            if (!blank(url) && !ownApp && !url(url)) findings.add(finding("local-permissions-url", LintSeverity.ERROR, project, "'" + url + "' is not an http(s) URL."));
        }
        if (idp != null && !blank(a.tokenIssuer()) && a.tokenIssuer().trim().equals(idp.issuer())) {
            findings.add(finding("local-permissions-issuer", LintSeverity.ERROR, project,
                    "The internal tokens have the issuer of the identity provider: give the gateway one of its own, or a provider's token could pass for one."));
        }
        var scope = project.scope();
        if (scope != null && (scope.grantType() == null || !scope.grantType().matches(PermissionModel.CONTEXT))) {
            findings.add(finding("local-permissions-scope", LintSeverity.ERROR, project,
                    "The scope needs the kind permissions are granted in (scope.grantType, in lower case): with «store», a row of palma asks for a grant in store:palma."));
        }
        if (scope == null && project.tenancyStrategy() == io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.TenancyStrategy.SHARED_SCHEMA) {
            findings.add(finding("local-permissions-scope", LintSeverity.ERROR, project, "SHARED_SCHEMA with locally managed permissions needs a scope with its grantType."));
        }
        if (idp != null && !blank(idp.publishedByExternalSystemId()) && idp.userManagement() == UserManagement.MANAGED) {
            findings.add(finding("read-only-provider", LintSeverity.ERROR, idp, "An external system publishes it: its users are not ours to create or disable. Set it READ_ONLY."));
        }
    }

    private static void catalog(List<BoundedContextEntity> contexts, List<LintFinding> findings) {
        var owners = new HashMap<String, String>();
        for (var bc : contexts) {
            if (bc.permissionCatalog() == null) continue;
            var context = PermissionModel.contextOf(bc);
            if (!context.matches(PermissionModel.CONTEXT)) {
                findings.add(finding("permission-name", LintSeverity.ERROR, bc, "'" + context + "' cannot be the name of a context in a token: lower case letters, digits, - and _."));
            }
            var other = owners.putIfAbsent(context, bc.name());
            if (other != null) {
                findings.add(finding("permission-context-shared", LintSeverity.ERROR, bc, "It has the same context in the tokens (" + context + ") as " + other + ": each owns its permissions."));
            }
            var names = new HashSet<String>();
            for (var p : bc.permissionCatalog().permissions()) {
                if (blank(p.name()) || !p.name().matches(PermissionModel.NAME)) {
                    findings.add(finding("permission-name", LintSeverity.ERROR, bc, "'" + p.name() + "' is not the name of a permission: a concrete action, like orders.cancel."));
                } else if (!names.add(p.name())) {
                    findings.add(finding("permission-name", LintSeverity.ERROR, bc, p.name() + " is declared twice."));
                }
            }
        }
    }

    private static void lock(ProjectEntity project, PermissionModel permissions, Path modelDir, List<LintFinding> findings) {
        try {
            var lock = PermissionLock.read(modelDir);
            lock.retiredBy(permissions.byContext()).forEach(gone -> findings.add(finding("permission-retired", LintSeverity.WARNING, project,
                    gone + " is no longer in the model. Generating retires its bit for good, and whoever has it loses it."
                            + " If it only changed its name, it is a new permission: grant it again.")));
            PermissionLock.released(modelDir).ifPresent(released -> lock.changesOfOwnerSince(released).forEach(problem -> findings.add(
                    finding("permission-owner-changed", LintSeverity.ERROR, project, PermissionLock.FILE + " — " + problem + ". Restore it from git: it only grows."))));
        } catch (IllegalArgumentException e) {
            findings.add(finding("permission-lock", LintSeverity.ERROR, project, PermissionLock.FILE + ": " + e.getMessage() + ". Restore it from git: without it, bits could change owner."));
        }
        for (var imported : project.authorization().importedCatalogs()) {
            var file = modelDir == null ? null : modelDir.resolve(imported);
            try {
                if (file == null || !Files.isRegularFile(file)) throw new IllegalArgumentException("there is no such file");
                var shared = new HashSet<>(PermissionLock.parse(Files.readString(file)).contexts().keySet());
                shared.retainAll(permissions.byContext().keySet());
                if (!shared.isEmpty()) throw new IllegalArgumentException("it brings " + shared + ", which this model owns");
            } catch (IllegalArgumentException | java.io.IOException e) {
                findings.add(finding("permission-import", LintSeverity.ERROR, project, "The catalog " + imported + ": " + e.getMessage() + "."));
            }
        }
    }

    // ─── What everything exposed asks for ──────────────────────────────────────

    private static void policies(Collection<?> elements, PermissionModel permissions, List<LintFinding> findings) {
        var aggregates = all(elements, AggregateEntity.class);
        var crud = new HashMap<String, String>(); // what a CRUD use case asks for, when only its aggregate says it
        for (var a : aggregates) {
            var p = a.permissions();
            if (p == null) continue;
            var ids = CrudUseCases.idsOf(a.id());
            for (int i = 0; i < 3; i++) {
                var said = List.of(some(p.createPermissionId()), some(p.updatePermissionId()), some(p.deletePermissionId())).get(i);
                if (!said.isEmpty()) crud.put(ids.get(i), said);
            }
        }
        var called = calledByTheSystem(elements);
        for (var u : all(elements, UseCaseEntity.class)) {
            var asks = !blank(u.permissionId()) ? u.permissionId() : crud.get(u.id());
            if (!blank(u.permissionId()) && u.publicAccess()) {
                findings.add(finding("public-with-permission", LintSeverity.ERROR, u, "It is public and asks for a permission: whoever does not sign in has none."));
            }
            var reached = u.exposedAsRest() || u.exposedAsUi() || !called.contains(u.id()); // only the system runs the rest
            if (blank(asks) && !u.publicAccess() && reached) {
                findings.add(finding("permission-missing", LintSeverity.ERROR, u,
                        "It asks for no permission, so nobody could run it. Choose one (permissionId), or declare it public."));
            }
            if (u.allowedRoles() != null && !u.allowedRoles().isEmpty()) {
                findings.add(finding("roles-ignored", LintSeverity.WARNING, u, "allowedRoles is not used with locally managed permissions: it asks for its permission."));
            }
        }
        var readable = new HashSet<String>();
        for (var a : aggregates) if (a.permissions() != null && !blank(a.permissions().viewPermissionId())) readable.add(a.id());
        for (var q : all(elements, QueryServiceEntity.class)) {
            var ofItsAggregate = aggregates.stream().anyMatch(a -> readable.contains(a.id()) && ("qs-crud-" + a.id()).equals(q.id()));
            if (blank(q.permissionId()) && !ofItsAggregate) {
                findings.add(finding("permission-missing", LintSeverity.ERROR, q, "It asks for no permission, so nobody could read it. Choose one (permissionId)."));
            }
        }
        var shown = shown(elements);
        for (var a : aggregates) {
            if (!shown.contains(a.id())) continue;
            var missing = new ArrayList<String>();
            if (!readable.contains(a.id())) missing.add("view");
            var ids = CrudUseCases.idsOf(a.id());
            var changedByOperations = !a.operations().isEmpty() && !Boolean.TRUE.equals(a.editable());
            for (int i = 0; i < 3; i++) {
                int at = i;
                var own = all(elements, UseCaseEntity.class).stream().anyMatch(u -> u.id().equals(ids.get(at)) && !blank(u.permissionId()));
                if (!own && !crud.containsKey(ids.get(i)) && !(changedByOperations && i == 1)) missing.add(List.of("create", "update", "delete").get(i));
            }
            if (!missing.isEmpty()) {
                findings.add(finding(missing.contains("view") ? "permission-missing" : "permission-not-offered",
                        missing.contains("view") ? LintSeverity.ERROR : LintSeverity.WARNING, a,
                        "Its screens ask for no permission to " + String.join(", ", missing) + ": nobody can. Choose them (permissions), if somebody should."));
            }
        }
    }

    /**
     * The fields only some may see. The value is taken away where the rows are read, so what shows them some
     * other way (a history, a read model, a search) is refused, and so is what somebody types: saving a form
     * that does not show it would leave it empty.
     */
    private static void fields(Collection<?> elements, PermissionModel permissions, List<LintFinding> findings) {
        for (var a : all(elements, AggregateEntity.class)) {
            if (guarded(a).isEmpty()) continue;
            var model = all(elements, ModelEntity.class).stream().filter(m -> m.id().equals(a.modelId())).findFirst();
            var seen = new HashSet<String>();
            for (var p : guarded(a)) {
                var field = model.stream().filter(m -> m.fields() != null).flatMap(m -> m.fields().stream()).filter(f -> f.id() != null && f.id().equals(p.fieldId())).findFirst();
                var problem = field.isEmpty() ? "it has no field " + p.fieldId()
                        : !seen.add(p.fieldId()) ? field.get().name() + " asks for two permissions"
                        : permissions.key(p.permissionId()).isEmpty() ? field.get().name() + " asks for a permission no context declares (" + p.permissionId() + ")"
                        : !Boolean.TRUE.equals(field.get().readOnly()) && !field.get().workedOut() && !field.get().numbered()
                                ? field.get().name() + " is typed in the form, and saving it without seeing it would empty it: only a field nobody types (computed, readOnly)"
                        : !field.get().basicType() || GenerateCodeUseCase.isText(field.get()) || field.get().type() == FieldDataType.file || field.get().type() == FieldDataType.array
                                ? field.get().name() + " is found by searching and may name the row: only amounts, numbers, dates and yes/no"
                        : null;
                if (problem != null) findings.add(finding("field-permission", LintSeverity.ERROR, a, "Its field permissions: " + problem + "."));
            }
            if (a.audited() || a.eventSourcingEnabled() || a.persistenceType() == AggregatePersistenceType.EVENT_SOURCED) {
                findings.add(finding("field-permission", LintSeverity.ERROR, a, "Its history keeps the whole row and would show the fields that ask for a permission."));
            }
            for (var rm : all(elements, ReadModelEntity.class)) {
                if (a.id().equals(rm.aggregateId()) || a.modelId() != null && a.modelId().equals(rm.modelId())) {
                    findings.add(finding("field-permission", LintSeverity.ERROR, rm, "It shows the rows of " + a.name() + " without the permissions its fields ask for."));
                }
            }
        }
    }

    private static List<FieldPermissionEntity> guarded(AggregateEntity a) {
        return a.permissions() == null || a.permissions().fieldPermissions() == null ? List.of() : a.permissions().fieldPermissions();
    }

    /** The ways in that do not cross the gateway that checks permissions: not generated yet. */
    private static void unsupported(ProjectEntity project, Collection<?> elements, List<LintFinding> findings) {
        for (var u : all(elements, UseCaseEntity.class)) {
            if (u.exposedAsGrpc() || u.exposedAsMcp() || u.exposedAsSoap()) {
                findings.add(finding("permission-channel", LintSeverity.ERROR, u, "With locally managed permissions a use case is reached from its screen or its REST API:"
                        + " gRPC, SOAP and MCP do not come in through the gateway that checks them."));
            }
        }
        if (!all(elements, WorkflowEntity.class).isEmpty() || !all(elements, ProcessEntity.class).isEmpty()) {
            findings.add(finding("permission-channel", LintSeverity.ERROR, project, "Workflows with locally managed permissions are not generated yet:"
                    + " the engine calls with an identity of its own, which has no permissions."));
        }
    }

    private static Set<String> calledByTheSystem(Collection<?> elements) {
        var ids = new HashSet<String>();
        all(elements, ScheduledTriggerEntity.class).forEach(t -> ids.add(some(t.useCaseId())));
        all(elements, SubscriptionEntity.class).forEach(s -> {
            if (s.actions() != null) s.actions().forEach(x -> ids.add(some(x.useCaseId())));
        });
        all(elements, BoundedContextEntity.class).forEach(b -> {
            if (b.domainPolicies() != null) b.domainPolicies().forEach(p -> ids.add(some(p.useCaseId())));
        });
        ids.remove("");
        return ids;
    }

    /** The aggregates with a screen or an API of their rows. */
    private static Set<String> shown(Collection<?> elements) {
        var ids = new HashSet<String>();
        all(elements, UiAdapterEntity.class).forEach(ui -> menu(ui.menuItems(), ids));
        all(elements, PageEntity.class).forEach(p -> ids.add(some(p.aggregateId())));
        all(elements, ApiEntity.class).stream().filter(a -> a.id() != null && a.id().startsWith("api-crud-")).forEach(a -> ids.add(a.id().substring("api-crud-".length())));
        ids.remove("");
        return ids;
    }

    private static void menu(List<UiMenuItemEntity> items, Set<String> into) {
        if (items == null) return;
        for (var item : items) {
            into.add(some(item.aggregateId()));
            menu(item.children(), into);
        }
    }

    private static boolean url(String text) {
        try {
            var uri = URI.create(text.trim());
            return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static String some(String text) {
        return text == null ? "" : text;
    }

    private static <T> List<T> all(Collection<?> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static LintFinding finding(String rule, LintSeverity severity, Object element, String message) {
        var id = ((io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable) element).id();
        String name;
        try {
            name = (String) element.getClass().getMethod("name").invoke(element);
        } catch (ReflectiveOperationException e) {
            name = id;
        }
        return new LintFinding(rule, severity, element.getClass().getSimpleName().replaceAll("Entity$", ""), id, name, message);
    }
}
