package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetsMojoTest {
    @Test
    void reportsTargetsWithoutWritingTheGeneratedTree(@TempDir Path temp) throws Exception {
        var model = Files.writeString(temp.resolve("model.yaml"), """
                projects:
                - {id: shop, name: Shop, outputPath: "%s", serviceIds: [first, second, third]}
                services:
                - {id: first, name: First, moduleIds: [one, two]}
                - {id: second, name: Second, targetProfile: java-micronaut}
                - {id: third, name: Third, targetProfile: unknown}
                """.formatted(temp.resolve("out").toString().replace('\\', '/')));
        var report = temp.resolve("reports/targets.json");
        var mojo = new TargetsMojo();
        mojo.modelPath = model.toString();
        mojo.report = report.toString();
        var previous = System.getProperty("modux.model-file");
        mojo.execute();
        var plan = new ObjectMapper().readTree(report.toFile());
        assertEquals("shop", plan.get("projectId").asText());
        var targets = plan.get("targets");
        assertEquals(3, targets.size());
        assertEquals("first", targets.get(0).get("serviceId").asText());
        assertTrue(targets.get(0).get("defaulted").asBoolean());
        assertEquals("java-spring-boot", targets.get(0).get("profile").asText());
        assertEquals("SUPPORTED", targets.get(0).get("status").asText());
        assertEquals("two", targets.get(0).get("moduleIds").get(1).asText());
        assertEquals("EXPERIMENTAL", targets.get(1).get("status").asText());
        assertEquals("UNKNOWN", targets.get(2).get("status").asText());
        assertEquals(previous, System.getProperty("modux.model-file"));
        assertFalse(Files.exists(temp.resolve("out")));
    }
}
