package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentSharingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreBindingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreMode;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentTypeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.FileStorageProvider;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEnvironmentConfigEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.CatalogRulesTest.rec;
import static org.assertj.core.api.Assertions.assertThat;

class ContentRulesTest {

    static ModelEntity contract(String type) {
        var fieldType = java.util.Arrays.stream(ModelFieldEntity.class.getRecordComponents())
                .filter(c -> c.getName().equals("type")).findFirst().orElseThrow().getType();
        Object value = java.util.Arrays.stream(fieldType.getEnumConstants()).filter(c -> c.toString().equals(type)).findFirst().orElseThrow();
        return rec(ModelEntity.class, Map.of("id", "m", "name", "Contract", "fields", List.of(
                rec(ModelFieldEntity.class, Map.of("id", "f", "name", "signed", "type", value, "contentTypeId", "ct")))));
    }

    static ContentTypeEntity type(ContentSharingEntity sharing) {
        return new ContentTypeEntity("ct", "Signed contract", "bc", null, "cs", null, null, null, sharing, null);
    }

    static DeploymentEntity production(ContentStoreBindingEntity... bindings) {
        return rec(DeploymentEntity.class, Map.of("id", "d", "environments", List.of(rec(ProjectEnvironmentConfigEntity.class,
                Map.of("environment", "PROD", "contentStores", List.of(bindings))))));
    }

    static ContentStoreBindingEntity binding(FileStorageProvider provider, ContentStoreMode mode) {
        return new ContentStoreBindingEntity("cs", provider, mode, "b", null, null, null);
    }

    static List<String> rules(Object... elements) {
        return ContentRules.check(List.of(elements)).stream().map(LintFinding::ruleId).toList();
    }

    @Test
    void aWellDeclaredContentSaysNothing() {
        assertThat(rules(contract("file"), type(new ContentSharingEntity(List.of("role"), "P7D", null)),
                production(binding(FileStorageProvider.S3, ContentStoreMode.PROVIDED)))).isEmpty();
        assertThat(rules(contract("file"), type(null))).isEmpty();
    }

    @Test
    void aContentNeedsAFileFieldAndARow() {
        assertThat(rules(contract("string"), type(null))).containsExactly("content-field-type");
        assertThat(rules(contract("file"), type(null), rec(AggregateEntity.class,
                Map.of("id", "a", "name", "Contract", "modelId", "m", "eventSourcingEnabled", true))))
                .containsExactly("content-event-sourced");
    }

    @Test
    void sharingSaysItsLimits() {
        assertThat(rules(type(new ContentSharingEntity(List.of(), null, null))))
                .containsExactly("content-sharing-unlimited", "content-sharing-anybody");
        assertThat(rules(type(new ContentSharingEntity(List.of("role"), "7 days", 0))))
                .containsExactly("content-sharing-duration", "content-sharing-uses");
    }

    @Test
    void whereEachEnvironmentKeepsThem() {
        assertThat(rules(contract("file"), type(null), production())).containsExactly("content-store-production");
        assertThat(rules(contract("file"), type(null), production(binding(FileStorageProvider.S3, ContentStoreMode.DEPLOYED))))
                .containsExactly("content-store-production");
        assertThat(rules(contract("file"), type(null), production(binding(FileStorageProvider.GCS, ContentStoreMode.PROVIDED))))
                .containsExactly("content-store-provider");
        // a type no field holds keeps nothing anywhere
        assertThat(rules(type(null), production())).isEmpty();
        assertThat(rules(new ContentStoreEntity("a", "Media files", null, null), new ContentStoreEntity("b", "media-files", null, null)))
                .containsExactly("content-store-name");
    }
}
