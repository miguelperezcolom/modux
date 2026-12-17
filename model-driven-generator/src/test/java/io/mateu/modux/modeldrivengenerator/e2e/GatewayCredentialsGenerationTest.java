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
 * A gateway's credentials come from configuration, never from the model or the generated code; an
 * OAuth2 client-credentials gateway asks for its token, keeps it and renews it.
 */
@SpringBootTest
class GatewayCredentialsGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void anOAuth2GatewayTakesItsCredentialsFromConfiguration(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, """
                projects:
                - id: p
                  name: Hotel
                  packageName: com.acme.hotel
                  outputPath: %s
                  serviceIds: [svc]
                services:
                - {id: svc, name: integraciones, port: 8082, moduleIds: [mod], gatewayIds: [gw]}
                boundedContexts:
                - {id: bc, name: AclOpera, useCaseIds: [uc]}
                modules:
                - {id: mod, name: AclOpera, boundedContextId: bc, main: true}
                models:
                - id: m-in
                  name: Peticion
                  fields:
                  - {id: f1, name: codigo, basicType: true, type: string}
                useCases:
                - id: uc
                  name: Reservar
                  exposedAsRest: true
                  inputModelId: m-in
                  steps:
                  - {id: s1, name: Llamar, type: CallGateway, gatewayId: gw, gatewayOperationId: op}
                gateways:
                - id: gw
                  name: Opera
                  baseUrl: https://opera.example
                  authType: OAuth2ClientCredentials
                  authOAuth2TokenUrl: https://opera.example/oauth/v1/tokens
                  authOAuth2Scopes: urn:opc:hgbu:ws:__myscopes__
                  authApiKeyHeaderName: x-app-key
                  operations:
                  - {id: op, name: crear, httpMethod: POST, path: /reservations, inputModelId: m-in}
                """.formatted(output));
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        String impl;
        try (Stream<Path> walk = Files.walk(output)) {
            impl = Files.readString(walk.filter(p -> p.getFileName().toString().equals("OperaGatewayImpl.java"))
                    .findFirst().orElseThrow());
        }
        assertThat(impl).contains("modux.gateway.opera.", "setting(\"client-id\", \"\")", "setting(\"client-secret\", \"\")",
                "headers.setBearerAuth(token())", "accessTokenExpiry", "\"grant_type\", \"client_credentials\"",
                "setting(\"token-url\", \"https://opera.example/oauth/v1/tokens\")", "headers.set(\"x-app-key\", apiKey)");
        assertThat(impl).doesNotContain("TODO");

        // and its consumer contract test: the adapter against the double, token URL into it
        String contract;
        try (Stream<Path> walk = Files.walk(output)) {
            contract = Files.readString(walk.filter(p -> p.getFileName().toString().equals("OperaGatewayContractTest.java"))
                    .findFirst().orElseThrow());
        }
        assertThat(contract).contains("usingFilesUnderClasspath(\"contract/opera\")",
                "\"modux.gateway.opera.token-url\", url + \"/opera/oauth/v1/tokens\"",
                "void crearMatchesTheContract()", "gateway.crear(");
        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.anyMatch(p -> p.toString().endsWith("contract/opera/mappings/opera.json"))).isTrue();
        }
    }
}
