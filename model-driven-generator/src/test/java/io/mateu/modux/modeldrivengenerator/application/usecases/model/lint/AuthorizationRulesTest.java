package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionLock;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthorizationRulesTest {

    static final AuthorizationEntity LOCAL = AuthorizationEntity.builder().mode(AuthorizationMode.LOCAL_PERMISSIONS)
            .identityProviderId("idp").externalAudience("shop").accessServiceUrl("https://access.example.test").tokenIssuer("https://gateway.example.test").build();

    static final ScheduledTriggerEntity NIGHTLY = new ScheduledTriggerEntity("t", "Nightly", "0 0 3 * * *", null, "Cancel", null, null,
            null, null, null, null, null, false, false, null, null);

    static ProjectEntity project(AuthorizationEntity authorization) {
        return ProjectEntity.builder().id("p").name("Shop").authorization(authorization).build();
    }

    static IdentityProviderEntity.IdentityProviderEntityBuilder idp() {
        return IdentityProviderEntity.builder().id("idp").name("Company").issuer("https://id.example.test/realms/shop");
    }

    static BoundedContextEntity context(String id, String context, String... permissions) {
        return BoundedContextEntity.builder().id(id).name(id).permissionCatalog(new PermissionCatalogEntity(context,
                java.util.Arrays.stream(permissions).map(p -> new PermissionEntity(id + "-" + p, p, null)).toList())).build();
    }

    static UseCaseEntity.UseCaseEntityBuilder useCase(String id) {
        return UseCaseEntity.builder().id(id).name(id);
    }

    static List<String> rules(Object... elements) {
        return AuthorizationRules.check(List.of(elements), null).stream().map(f -> f.severity() + " " + f.ruleId()).distinct().toList();
    }

    @Test
    void aProjectThatGoesByTheProvidersRolesIsLeftAlone() {
        assertThat(rules(project(null), idp().build(), useCase("Cancel").build())).isEmpty();
        assertThat(rules(project(AuthorizationEntity.builder().mode(AuthorizationMode.PROVIDER_ROLES).build()), useCase("Cancel").build())).isEmpty();
        assertThat(rules(project(null), context("Sales", null, "orders.view"))).containsExactly("WARNING permissions-unused");
    }

    @Test
    void aCompleteConfigurationPasses() {
        assertThat(rules(project(LOCAL), idp().build(), context("Sales", null, "orders.cancel"), useCase("Cancel").permissionId("Sales-orders.cancel").build(),
                useCase("Catalogue").publicAccess(true).build())).isEmpty();
    }

    @Test
    void anIncompleteConfigurationSaysEverythingItLacks() {
        var found = AuthorizationRules.check(List.of(project(AuthorizationEntity.builder().mode(AuthorizationMode.LOCAL_PERMISSIONS).build())), null);
        assertThat(found).singleElement().satisfies(f -> assertThat(f.message()).contains("identityProviderId", "accessServiceUrl", "tokenIssuer", "externalAudience"));
        assertThat(rules(project(LOCAL), idp().issuer(null).build())).containsExactly("ERROR local-permissions-incomplete");
        assertThat(rules(project(LOCAL.toBuilder().accessServiceId("svc").build()), idp().build())).containsExactly("ERROR local-permissions-incomplete");
        assertThat(rules(project(LOCAL.toBuilder().tokenIssuer("https://id.example.test/realms/shop").build()), idp().build())).containsExactly("ERROR local-permissions-issuer");
        assertThat(rules(project(LOCAL.toBuilder().accessServiceUrl("access:8080").build()), idp().build())).containsExactly("ERROR local-permissions-url");
        assertThat(rules(project(LOCAL).toBuilder().scope(ScopeEntity.builder().field("storeId").build()).build(), idp().build())).containsExactly("ERROR local-permissions-scope");
        assertThat(rules(project(LOCAL), idp().publishedByExternalSystemId("partner").userManagement(UserManagement.MANAGED).build())).containsExactly("ERROR read-only-provider");
    }

    @Test
    void aSecondFactorSaidWhereNobodySignsInIsTold() {
        assertThat(rules(project(LOCAL.toBuilder().secondFactor(true).build()), idp().build())).containsExactly("WARNING second-factor-elsewhere");
        assertThat(rules(project(LOCAL.toBuilder().secondFactor(false).build()), idp().build())).isEmpty();
    }

    @Test
    void whatIsExposedAsksForAPermission() {
        var sales = context("Sales", null, "orders.view", "orders.cancel");
        assertThat(rules(project(LOCAL), idp().build(), sales, useCase("Cancel").build())).containsExactly("ERROR permission-missing");
        assertThat(rules(project(LOCAL), idp().build(), sales, useCase("Cancel").publicAccess(true).permissionId("Sales-orders.cancel").build())).containsExactly("ERROR public-with-permission");
        assertThat(rules(project(LOCAL), idp().build(), sales, new QueryServiceEntity("q", "Orders", "Sales", null, List.of()))).containsExactly("ERROR permission-missing");
        var ui = UiAdapterEntity.builder().id("ui").name("App").menuItems(List.of(new UiMenuItemEntity("Orders", null, null, null, null, List.of(), "m", null, null, "order", null, null))).build();
        var order = AggregateEntity.builder().id("order").name("Order");
        assertThat(rules(project(LOCAL), idp().build(), sales, ui, order.build())).containsExactly("ERROR permission-missing");
        assertThat(rules(project(LOCAL), idp().build(), sales, ui, order.permissions(new CrudPermissionsEntity("Sales-orders.view", null, null, null)).build()))
                .containsExactly("WARNING permission-not-offered");
    }

    @Test
    void aFieldOnlySomeMaySeeIsOneNobodyTypesAndNothingElseShows() {
        var sales = context("Sales", null, "orders.view", "margins.view");
        java.util.function.Function<String, FieldPermissionEntity> margin = p -> new FieldPermissionEntity("m-margin", p);
        java.util.function.Function<List<FieldPermissionEntity>, AggregateEntity> order = asked -> AggregateEntity.builder().id("order").name("Order").modelId("m")
                .permissions(new CrudPermissionsEntity("Sales-orders.view", null, null, null, asked)).build();
        var good = order.apply(List.of(margin.apply("Sales-margins.view")));
        assertThat(rules(project(LOCAL), idp().build(), sales, row(FieldDataType.money, true), good)).isEmpty();
        assertThat(rules(project(LOCAL), idp().build(), sales, row(FieldDataType.money, false), good)).containsExactly("ERROR field-permission"); // typed
        assertThat(rules(project(LOCAL), idp().build(), sales, row(FieldDataType.string, true), good)).containsExactly("ERROR field-permission"); // searched
        assertThat(rules(project(LOCAL), idp().build(), sales, row(FieldDataType.money, true), order.apply(List.of(margin.apply("nobody"))))).containsExactly("ERROR field-permission");
        assertThat(rules(project(LOCAL), idp().build(), sales, row(FieldDataType.money, true), good.toBuilder().audited(true).build())).containsExactly("ERROR field-permission");
        assertThat(rules(project(null), sales, row(FieldDataType.money, true), good)).contains("ERROR field-permission");
    }

    private static ModelEntity row(FieldDataType type, boolean readOnly) {
        return new com.fasterxml.jackson.databind.ObjectMapper().convertValue(java.util.Map.of("id", "m", "name", "Order", "fields",
                List.of(java.util.Map.of("id", "m-margin", "name", "margin", "basicType", true, "type", type.name(), "readOnly", readOnly))), ModelEntity.class);
    }

    @Test
    void whatIsNotGeneratedYetIsRefusedNotIgnored() {
        var sales = context("Sales", null, "orders.cancel");
        var cancel = useCase("Cancel").permissionId("Sales-orders.cancel");
        assertThat(rules(project(LOCAL), idp().build(), sales, cancel.exposedAsGrpc(true).build())).containsExactly("ERROR permission-channel");
        assertThat(rules(project(LOCAL), idp().build(), sales, cancel.exposedAsGrpc(false).build(), NIGHTLY)).isEmpty(); // the system may
        assertThat(rules(project(LOCAL), idp().build(), sales, cancel.permissionId(null).exposedAsRest(true).build(), NIGHTLY))
                .containsExactly("ERROR permission-missing"); // but nobody else without saying who
        assertThat(rules(project(LOCAL), idp().build(), sales, WorkflowEntity.builder().id("w").name("w").build())).containsExactly("ERROR permission-channel");
    }

    @Test
    void namesAreConcreteActionsAndEachContextOwnsItsOwn() {
        assertThat(rules(project(LOCAL), idp().build(), context("Sales", null, "Orders Cancel", "a.b", "a.b"))).containsExactly("ERROR permission-name");
        assertThat(rules(project(LOCAL), idp().build(), context("Sales", "x", "a.b"), context("Stock", "x", "a.b"))).containsExactly("ERROR permission-context-shared");
    }

    @Test
    void theLockAndTheImportedCatalogsAreChecked(@TempDir Path dir) throws Exception {
        PermissionLock.empty().with(Map.of("sales", List.of("orders.view", "orders.cancel"))).write(dir);
        var elements = new ArrayList<Object>(List.of(project(LOCAL), idp().build(), context("Sales", null, "orders.view")));
        assertThat(AuthorizationRules.check(elements, dir)).extracting(LintFinding::ruleId).containsExactly("permission-retired");

        Files.writeString(dir.resolve("other.json"), "{\"stock\":{\"v\":1,\"bits\":[\"stock.view\"]}}");
        Files.writeString(dir.resolve("clash.json"), "{\"sales\":{\"v\":1,\"bits\":[\"orders.view\"]}}");
        elements.set(0, project(LOCAL.toBuilder().importedCatalogs(List.of("other.json", "clash.json", "gone.json")).build()));
        assertThat(AuthorizationRules.check(elements, dir)).extracting(LintFinding::ruleId).containsExactly("permission-retired", "permission-import", "permission-import");

        var baseline = dir.resolve("released.lock");
        Files.writeString(baseline, "{\"sales\":{\"v\":1,\"bits\":[\"orders.cancel\",\"orders.view\"]}}");
        System.setProperty("modux.permissions.baseline", baseline.toString());
        try {
            assertThat(AuthorizationRules.check(elements, dir)).extracting(LintFinding::ruleId).contains("permission-owner-changed");
        } finally {
            System.clearProperty("modux.permissions.baseline");
        }
        Files.writeString(dir.resolve(PermissionLock.FILE), "<<<<<<<");
        assertThat(AuthorizationRules.check(elements, dir)).extracting(LintFinding::ruleId).contains("permission-lock");
    }
}
