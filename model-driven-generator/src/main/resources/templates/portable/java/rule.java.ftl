package app.rules;

import com.fasterxml.jackson.databind.JsonNode;

// Developer-owned. Keep checks pure and deterministic. Return null for unknown rule IDs.
public final class ${op.name}Rules {
    public static Boolean check(String ruleId, JsonNode candidate) {
        return null;
    }
}
