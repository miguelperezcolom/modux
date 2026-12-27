package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.EventFormatRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Where the schemas of the AVRO events live in each environment: installed with the system, or somebody's. */
@SpringBootTest
class SchemaRegistryDeployTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    private static DeploymentEntity deployment(String json) throws Exception {
        return new ObjectMapper().readValue(json, DeploymentEntity.class);
    }

    @Test
    void it_is_installed_unless_the_environment_has_one(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        repository.save(new ObjectMapper().readValue("""
                {"id":"ev-avro","name":"Greeted","serializationFormat":"AVRO"}""", DomainEventEntity.class));
        repository.save(deployment("""
                {"id":"%s","environments":[
                  {"environment":"DEV","deployTarget":"KUBERNETES"},
                  {"environment":"PROD","deployTarget":"KUBERNETES","schemaRegistryUrl":"https://registry.example.com"}]}
                """.formatted(DeploymentEntity.idFor("hola"))));

        generateCode.handle(new GenerateCodeCommand("hola", tmp.resolve("out").toString(), null, false));

        assertThat(Files.readString(tmp.resolve("out/deploy/k8s/dev.yaml")))
                .contains("name: schema-registry", "APICURIO_STORAGE_KIND, value: kafkasql", "http://schema-registry:8080/apis/ccompat/v7")
                .doesNotContain("SCHEMA_REGISTRY_PASSWORD");
        assertThat(Files.readString(tmp.resolve("out/deploy/k8s/prod.yaml")))
                .contains("value: \"https://registry.example.com\"", "MODUX_EVENTS_SCHEMA_REGISTRY_PASSWORD", "-schema-registry, key: password")
                .doesNotContain("apicurio");
    }

    @Test
    void a_password_in_the_url_is_an_error() throws Exception {
        var findings = EventFormatRules.check(List.of(deployment("""
                {"id":"d","environments":[{"environment":"PROD","schemaRegistryUrl":"https://u:p@registry.example.com"},
                                          {"environment":"DEV","schemaRegistryUrl":"https://registry.example.com/a@b"}]}""")), null);
        assertThat(findings).hasSize(1);
        assertThat(findings.getFirst().message()).contains("never in the model").doesNotContain("u:p");
    }

    @Test
    void asyncApiUsesThePublishedSchemaAndHonorsJsonOverrides(@TempDir Path tmp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.writeString(model, Files.readString(MODEL)
                .replace("  serviceIds:", "  eventFormat: AVRO\n  serviceIds:")
                .replace("  useCaseIds:", "  domainEventIds: [first, second]\n  useCaseIds:") + """

                domainEvents:
                - id: first
                  name: Greeted
                  modelId: model-saludar
                  integrationModelId: model-saludo
                  publishAsIntegrationEvent: true
                  topicName: greeting
                - id: second
                  name: Received
                  modelId: model-saludar
                  publishAsIntegrationEvent: true
                  topicName: receipt
                  serializationFormat: JSON
                """);
        repository.loadFrom(model.toString());
        generateCode.handle(new GenerateCodeCommand("hola", tmp.resolve("out").toString(), null, false));
        var docs = tmp.resolve("out/docs");
        var api = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper()
                .readTree(docs.resolve("asyncapi/Hola.asyncapi.yaml").toFile());
        var message = api.at("/components/messages/Greeted");
        assertThat(message.path("contentType").asText()).isEqualTo("application/vnd.apache.avro+binary");
        assertThat(message.path("schemaFormat").asText()).isEqualTo("application/vnd.apache.avro;version=1.9.0");
        assertThat(message.path("x-schema-registry-subject").asText()).isEqualTo("greeting-value");
        var schema = new ObjectMapper().readTree(docs.resolve("avro/Greeted.avsc").toFile());
        assertThat(message.path("payload")).isEqualTo(schema);
        assertThat(schema.at("/fields/0/name").asText()).isEqualTo("mensaje");
        var json = api.at("/components/messages/Received");
        assertThat(json.path("contentType").asText()).isEqualTo("application/json");
        assertThat(json.has("schemaFormat")).isFalse();
        assertThat(json.at("/payload/$ref").asText()).isEqualTo("#/components/schemas/Saludar");
    }
}
