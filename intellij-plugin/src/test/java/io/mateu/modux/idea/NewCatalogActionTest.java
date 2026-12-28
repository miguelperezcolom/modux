package io.mateu.modux.idea;

import junit.framework.TestCase;

/**
 * A new catalog is born with its project: without one nothing can be generated, and no gesture in
 * the editor creates it later.
 */
public class NewCatalogActionTest extends TestCase {

    public void testTheSeededProjectIsGeneratable() {
        var yaml = NewCatalogAction.projectYaml("mi-biblioteca", "Mi Biblioteca");

        assertTrue(yaml.contains("id: \"mi-biblioteca\"\n"));
        assertTrue(yaml.contains("name: \"Mi Biblioteca\"\n"));
        // a valid Java package, which the generator requires
        assertTrue(yaml.contains("packageName: com.example.mibiblioteca\n"));
        assertTrue(yaml.contains("outputPath: generated\n"));
    }

    public void testNamesAreQuotedAndPackagesAreJavaIdentifiers() {
        assertTrue(NewCatalogAction.projectYaml("2026", "2026").contains("com.example.app2026"));
        assertTrue(NewCatalogAction.projectYaml("class", "Class").contains("com.example.appclass"));
        assertTrue(NewCatalogAction.projectYaml("team", "Team \"A\"").contains("Team \\\"A\\\""));
    }

    public void testModularAndClassicIdeVariantsUseTheSameGenerator() {
        assertEquals("0.7.0", NewCatalogAction.generatorVersion("0.7.0.1"));
        assertEquals("0.7.0", NewCatalogAction.generatorVersion("0.7.0"));
        assertEquals("0.7.1-SNAPSHOT", NewCatalogAction.generatorVersion("0.7.1-SNAPSHOT"));
    }

    public void testStarterPomPinsTheMatchingPlugin() {
        var pom = NewCatalogAction.starterPom("greetings", "0.7.0");
        assertTrue(pom.contains("<artifactId>greetings</artifactId>"));
        assertTrue(pom.contains("<artifactId>modux-maven-plugin</artifactId>"));
        assertTrue(pom.contains("<version>0.7.0</version>"));
    }

    public void testReviewedCoordinatesAndOptionalFormatting() {
        var slug = ModuxActionSupport.slug("Trip Planner");
        var pom = NewCatalogAction.starterPom(slug, "0.7.0", "org.example.travel");
        var yaml = NewCatalogAction.projectYaml(slug, "Trip Planner", "org.example.trips");
        assertTrue(pom.contains("<groupId>org.example.travel</groupId>"));
        assertTrue(pom.contains("<artifactId>trip-planner</artifactId>"));
        assertTrue(yaml.contains("id: \"trip-planner\""));
        assertTrue(yaml.contains("name: \"Trip Planner\""));
        assertTrue(yaml.contains("packageName: org.example.trips"));
        assertFalse(StarterDialog.validPackage("org.class.travel"));
        assertFalse(StarterDialog.validPackage("org..test"));
        assertFalse(StarterDialog.validGroup("a</groupId>"));
        assertEquals(7L, NewCatalogAction.formatterOptions().lines().distinct().count());
        assertTrue(NewCatalogAction.formatterOptions().contains("--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"));
    }

    public void testANewModelAsksForTheMavenPluginOfThisVersion() throws Exception {
        assertTrue(NewCatalogAction.generatorVersion(NewCatalogAction.pluginVersion()).matches("[0-9]+[.][0-9]+[.][0-9]+"));
    }
}
