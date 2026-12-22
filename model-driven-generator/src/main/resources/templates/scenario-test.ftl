<#-- a plain comment on purpose: the formatter reflows a javadoc, and would split the mark -->
<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.custom;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.fail;

/*
 * Scenario (from the model) of ${scenario.owner}:
<#list scenario.lines as line>
 * ${line}
</#list>
 *
 * Yours: scaffolded once by Modux and never overwritten. Red until it is written, by you or by
 * `mvn modux:ai-complete`. Keep the next line, Modux finds this test by it even if you rename the class.
 * modux-scenario:${scenario.key}
 */
class ${scenario.className} {

    @Test
    @DisplayName("${scenario.name?j_string}")
    void ${scenario.method}() {
        fail("<#if uiEs>Pendiente de implementar «${scenario.name?j_string}» (${scenario.owner?j_string})<#else>«${scenario.name?j_string}» (${scenario.owner?j_string}) is not implemented yet</#if>: ${scenario.text?j_string}");
    }
}
