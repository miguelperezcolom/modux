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

    @Test
    void followsValueObjectsAndAKeyThatTheContractOmits() throws Exception {
        var snapshot = new ObjectMapper().readValue("""
                {
                  "models":[
                    {"id":"address","fields":[{"name":"street","piiClassification":"PII"}]},
                    {"id":"order","fields":[{"name":"deliverTo","valueObjectId":"Address"}]},
                    {"id":"signup","fields":[{"name":"email","piiClassification":"PII"},{"name":"ref"}]},
                    {"id":"public","fields":[{"name":"ref"}]}
                  ],
                  "valueObjects":[{"id":"Address","type":"Record","modelId":"address"}],
                  "domainEvents":[
                    {"id":"placed","modelId":"order","publishAsIntegrationEvent":true},
                    {"id":"byEmail","modelId":"signup","publishAsIntegrationEvent":true,"integrationModelId":"public","routingKeyField":"email"},
                    {"id":"byRef","modelId":"signup","publishAsIntegrationEvent":true,"integrationModelId":"public","routingKeyField":"ref"}
                  ]
                }
                """, ModelSnapshot.class);
        var findings = new LintRules.DataProtection().apply(snapshot);
        assertEquals(2, findings.size());
        assertTrue(findings.stream().anyMatch(f -> f.elementId().equals("placed")
                && f.severity() == LintSeverity.WARNING && f.message().contains("deliverTo.street")));
        assertTrue(findings.stream().anyMatch(f -> f.elementId().equals("byEmail") && f.severity() == LintSeverity.ERROR));
    }
}
