package io.mateu.modux.idea;

import junit.framework.TestCase;

public class CheckResultTest extends TestCase {
    private static final String CLEAN = "[INFO] Modux: model checked — 0 error(s), 0 warning(s)";
    private static final String EMPTY = "{\"findings\":[]}";

    public void testValidationAndReportAreIndependent() {
        var clean = CheckResult.read(0, CLEAN, null);
        assertEquals(CheckResult.State.MISSING, clean.state());
        assertEquals(0, clean.errors());
        assertEquals(0, clean.warnings());
        var warnings = CheckResult.read(0, CLEAN.replace("0 warning", "27 warning"), "not-json");
        assertEquals(CheckResult.State.INCOMPATIBLE, warnings.state());
        assertEquals(27, warnings.warnings());
        assertNull(warnings.report());
        assertEquals(-1, CheckResult.read(0, "BUILD SUCCESS", null).errors());
        assertEquals(1, CheckResult.read(0, CLEAN.replace("0 error", "1 error"), null).errors());
        assertEquals(2, CheckResult.read(0, "Modux: 2 dangling reference(s) in the model\n" + CLEAN, null).dangling());
    }

    public void testFailuresNeverDisplayAStaleReport() {
        var failed = CheckResult.read(1, CLEAN, EMPTY);
        assertEquals(CheckResult.State.FAILED, failed.state());
        assertNull(failed.report());
        assertEquals(-1, failed.errors());
    }

    public void testReportDrivesCountsAndNavigation() {
        assertEquals(CheckResult.State.READY, CheckResult.read(0, "", EMPTY).state());
        var error = CheckResult.read(0, "BUILD SUCCESS", """
                {"findings":[{"ruleId":"module","severity":"ERROR","message":"Missing module"}]}
                """);
        assertEquals(1, error.errors());
        assertTrue(error.report().contains("Missing module"));
        for (var json : new String[]{"[]", "{}", "null", "{\"findings\":[1]}", "{\"findings\":[{}]}"}) {
            assertEquals(CheckResult.State.INCOMPATIBLE, CheckResult.read(0, CLEAN, json).state());
        }
    }
}
