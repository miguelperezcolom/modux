package io.mateu.modux.idea;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Set;
import java.util.regex.Pattern;

/** A successful validateOnly Maven process can still have model errors or no navigable report. */
record CheckResult(String report, State state, int errors, int warnings, int dangling) {
    enum State { READY, MISSING, INCOMPATIBLE, FAILED }

    private static final Pattern SUMMARY = Pattern.compile(
            "Modux: model checked [—-] ([0-9]{1,8}) error[(]s[)], ([0-9]{1,8}) warning[(]s[)]");
    private static final Pattern DANGLING = Pattern.compile("Modux: ([0-9]{1,8}) dangling reference[(]s[)] in the model");
    private static final Set<String> LEVELS = Set.of("ERROR", "WARNING", "INFO");

    static CheckResult read(int exitCode, String output, String json) {
        if (exitCode != 0) return new CheckResult(null, State.FAILED, -1, -1, 0);
        int dangling = 0;
        var references = DANGLING.matcher(output);
        if (references.find()) dangling = Integer.parseInt(references.group(1));
        if (json != null) {
            try {
                var document = JsonParser.parseString(json).getAsJsonObject();
                if (document.has("findings") && document.get("findings").isJsonArray()) {
                    int errors = 0, warnings = 0;
                    for (var item : document.getAsJsonArray("findings")) {
                        var finding = item.getAsJsonObject();
                        if (!text(finding, "severity") || !text(finding, "message") || !text(finding, "ruleId")
                                || !LEVELS.contains(finding.get("severity").getAsString())
                                || !optionalArray(finding, "declares") || !optionalArray(finding, "fixes")) {
                            throw new JsonParseException("Incompatible finding");
                        }
                        switch (finding.get("severity").getAsString()) {
                            case "ERROR" -> errors++;
                            case "WARNING" -> warnings++;
                        }
                    }
                    // Serialize the parsed object for the bridge. Never execute raw Maven output.
                    return new CheckResult(new Gson().toJson(document), State.READY, errors, warnings, dangling);
                }
            } catch (IllegalStateException | JsonParseException ignored) {
                // Older plugins may print the summary without a compatible JSON report.
            }
        }
        var summary = SUMMARY.matcher(output);
        var known = summary.find();
        return new CheckResult(null, json == null ? State.MISSING : State.INCOMPATIBLE,
                known ? Integer.parseInt(summary.group(1)) : -1,
                known ? Integer.parseInt(summary.group(2)) : -1, dangling);
    }

    private static boolean text(JsonObject item, String field) {
        return item.has(field) && item.get(field).isJsonPrimitive() && item.getAsJsonPrimitive(field).isString();
    }

    private static boolean optionalArray(JsonObject item, String field) {
        return !item.has(field) || item.get(field).isJsonNull() || item.get(field).isJsonArray();
    }
}
