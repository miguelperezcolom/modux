<#assign pageSlug = pageSlug!(page.name?lower_case?replace("[^a-z0-9]","",'r'))>
<#assign moduleSlugVal = module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${project.packageName}.${moduleSlugVal}.infra.in.ui.pages.${pageSlug};

<#if ui??>
import io.mateu.uidl.annotations.UI;
</#if>
<#if pageRoute??>
import io.mateu.uidl.annotations.Route;
</#if>
import io.mateu.uidl.annotations.Title;
<#if layoutSpec??>
import io.mateu.uidl.annotations.UISpec;
</#if>
<#if page.favicon?has_content>
import io.mateu.uidl.annotations.FavIcon;
</#if>
<#if page.style?has_content>
import io.mateu.uidl.StyleConstants;
import io.mateu.uidl.annotations.Style;
</#if>
<#list treeImports as imp>
import ${imp};
</#list>
import io.mateu.uidl.fluent.Component;
<#if actionHandler??>
import io.mateu.uidl.interfaces.ActionHandler;
</#if>
<#if !(layoutSpec??) || treeNested?has_content>
import io.mateu.uidl.interfaces.ComponentTreeSupplier;
</#if>
import io.mateu.uidl.interfaces.HttpRequest;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

/**
 * Composed page: ${javaComment(page.name)} — <#if layoutSpec??>drawn in Mateu's visual editor (specs/ui/${javaComment(page.layoutFile)} of the model): its fields and actions bind by name.<#else>generated from its designed component tree.</#if>
 * Route: ${javaComment(page.route!'')}
 * Generated from PageEntity id=${javaComment(page.id)}
 */
@Service
@Scope("prototype")
<#if ui??>
<#assign uiPath = (ui.path?has_content)?then(ui.path, '')>
@UI(<#if ui.indexHtmlPath?has_content || ui.frontendComponentPath?has_content>value = "${jstr(uiPath)}"<#if ui.indexHtmlPath?has_content>, indexHtmlPath = "${jstr(ui.indexHtmlPath)}"</#if><#if ui.frontendComponentPath?has_content>, frontendComponentPath = "${jstr(ui.frontendComponentPath)}"</#if><#else>"${jstr(uiPath)}"</#if>)
</#if>
@Title("${jstr(page.title!page.name)}")
<#if layoutSpec??>
@UISpec("${jstr(layoutSpec)}")
</#if>
<#if pageRoute??>
@Route("${jstr(pageRoute)}")
</#if>
<#if page.favicon?has_content>
@FavIcon("${jstr(page.favicon)}")
</#if>
<#if page.style?has_content>
@Style(StyleConstants.${page.style})
</#if>
<#-- who may open it: a second line of defence; each read and each use case checks its own roles -->
<#if (pageRoles![])?has_content>
@io.mateu.uidl.annotations.EyesOnly(roles = {<#list pageRoles as role>"${jstr(role)}"<#sep>, </#sep></#list>})
</#if>
public class ${pageClassName!(page.name?cap_first?replace("[^a-zA-Z0-9]","",'r') + "Page")}<#assign does = (layoutSpec??)?then([], ['ComponentTreeSupplier']) + (actionHandler??)?then(['ActionHandler'], []) + (hydration??)?then(['PostHydrationHandler'], [])><#if does?has_content> implements ${does?join(', ')}</#if> {
<#if treeFields?has_content>

<#list treeFields as f>
    ${f}
</#list>
</#if>

<#if !(layoutSpec??)>
    @Override
    public Component component(HttpRequest httpRequest) {
        return ${componentTree};
    }
</#if>
<#if actionHandler??>

${actionHandler}
</#if>
<#if hydration??>

${hydration}
</#if>
<#if treeNested?has_content>
<#list treeNested as nestedClass>

${nestedClass}
</#list>
</#if>
}
