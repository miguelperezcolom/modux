package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DataProtectionTest {
    @Test
    void checksPublishedShapesNestedFieldsMixinsReadCopiesAndServicePolicy() throws Exception {
        var snapshot = new ObjectMapper().readValue("""
                {
                  "services":[{"id":"svc","outboxEncryptionEnabled":true}],
                  "models":[
                    {"id":"details","fields":[{"name":"email","piiClassification":"PII"}]},
                    {"id":"contact","mixinModelIds":["details"],"fields":[{"name":"parent","modelId":"contact"}]},
                    {"id":"order","fields":[{"name":"owner","modelId":"contact"}]},
                    {"id":"public","fields":[{"name":"ref","piiClassification":"NONE"}]}
                  ],
                  "domainEvents":[
                    {"id":"local","modelId":"order"},
                    {"id":"safe","modelId":"order","publishAsIntegrationEvent":true,"integrationModelId":"public"},
                    {"id":"shared","modelId":"order","publishAsIntegrationEvent":true}
                  ],
                  "integrationEvents":[{"id":"key","payloadModelId":"order","routingKeyField":"owner"}],
                  "readModels":[{"id":"view","modelId":"order"}]
                }
                """, ModelSnapshot.class);
        var findings = new LintRules.DataProtection().apply(snapshot);
        assertEquals(4, findings.size());
        assertTrue(findings.stream().anyMatch(f -> f.elementId().equals("svc") && f.severity() == LintSeverity.ERROR));
        assertTrue(findings.stream().anyMatch(f -> f.elementId().equals("key") && f.severity() == LintSeverity.ERROR));
        for (String id : java.util.List.of("shared", "view")) {
            assertTrue(findings.stream().anyMatch(f -> f.elementId().equals(id)
                    && f.severity() == LintSeverity.WARNING && f.message().contains("owner.email")));
        }
    }
}
