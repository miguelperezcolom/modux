<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.infra.in.ui;

import io.mateu.uidl.annotations.Menu;
import io.mateu.uidl.annotations.Title;
import io.mateu.uidl.annotations.UI;
import io.mateu.uidl.data.Text;
<#if idp?? || localPermissions>
import io.mateu.uidl.data.Anchor;
import io.mateu.uidl.data.Popover;
import io.mateu.uidl.data.VerticalLayout;
import io.mateu.uidl.fluent.Component;
import io.mateu.uidl.interfaces.HttpRequest;
import io.mateu.uidl.interfaces.WidgetSupplier;
import java.util.ArrayList;
import java.util.List;

</#if>
<#list menuModules as m>
import ${project.packageName}.${m.slug}.infra.in.ui.menu.${m.className};
</#list>
<#if uiPages?? && uiPages?has_content>
<#list uiPages as pg>
import ${project.packageName}.${pg.moduleSlug}.infra.in.ui.pages.${pg.pageSlug}.${pg.className};
</#list>
</#if>

<#if idp?? || localPermissions>
</#if>
<#if ui??>
<#assign uiPath = (ui.path?has_content)?then(ui.path, '')>
@UI(<#if ui.indexHtmlPath?has_content || ui.frontendComponentPath?has_content>value = "${jstr(uiPath)}"<#if ui.indexHtmlPath?has_content>, indexHtmlPath = "${jstr(ui.indexHtmlPath)}"</#if><#if ui.frontendComponentPath?has_content>, frontendComponentPath = "${jstr(ui.frontendComponentPath)}"</#if><#else>"${jstr(uiPath)}"</#if>)
@Title("${jstr(ui.name)}")
<#else>
@UI("")
@Title("${jstr(service.name)}")
</#if>
public class Home<#if idp?? || localPermissions> implements WidgetSupplier</#if> {

<#list menuModules as m>
    @Menu
    ${m.className} ${m.field};
</#list>
<#if uiPages?? && uiPages?has_content>
<#list uiPages as pg>
    @Menu
    ${pg.className} ${pg.field};
</#list>
</#if>
<#assign welcomeLines = []>
<#list service.modules![] as m>
<#if m.description?? && m.description?has_content><#assign welcomeLines = welcomeLines + [m.description]></#if>
</#list>
<#if welcomeLines?has_content>

    /** Default home: what this part of the system is about (its bounded contexts). */
    io.mateu.uidl.data.Text welcome = new io.mateu.uidl.data.Text("${welcomeLines?join("\n\n")?j_string}");
</#if>
<#if idp?? || localPermissions>

    /** The user widget: who is logged in and a way out. */
    @Override
    public List<Component> widgets(HttpRequest httpRequest) {
        List<Component> widgets = new ArrayList<>();
<#if !localPermissions>
        // who signed in at the identity provider: the system's own cookie carries it (ModuxAuthCookie)
</#if>
        var who = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (who != null && who.isAuthenticated() && !"anonymousUser".equals(who.getPrincipal())) {
<#if localPermissions>
            // the subject identifies the person; the name, which only the greeting uses, is what the provider calls them
            var called = who instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwt
                    && jwt.getToken().getClaimAsString("name") != null ? jwt.getToken().getClaimAsString("name") : who.getName();
</#if>
            widgets.add(Popover.builder()
                    .wrapped(Text.builder().text("<#if uiEs>Hola<#else>Hello</#if>, " + ${localPermissions?then("called", "who.getName()")})
                            .style("margin-right: 20px;")
                            .build())
                    .content(VerticalLayout.builder().content(List.of(
                                    new Text("<#if uiEs>Usuario<#else>User</#if>: " + ${localPermissions?then("called", "who.getName()")}),
                                    new Anchor("<#if uiEs>Salir<#else>Log out</#if>", "/logout"))
                            ).spacing(true)
                            .padding(true)
                            .build())
                    .build());
        }
        return widgets;
    }
</#if>

}
