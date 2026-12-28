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
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;
<#if homePage??>
import ${project.packageName}.${homePage.moduleSlug}.infra.in.ui.pages.${homePage.pageSlug}.${homePage.className};
</#if>
<#if menuPages?? && menuPages?has_content>
<#list menuPages as pg>
import ${project.packageName}.${pg.moduleSlug}.infra.in.ui.pages.${pg.pageSlug}.${pg.className};
</#list>
</#if>
<#if menuUseCases?? && menuUseCases?has_content>
<#list menuUseCases as pg>
import ${project.packageName}.${pg.moduleSlug}.infra.in.ui.pages.${pg.pageSlug}.${pg.className};
</#list>
</#if>
<#list menuCruds![] as crud>
import ${project.packageName}.${crud.moduleSlug}.infra.in.ui.pages.${crud.slug}.${crud.name}CrudOrchestrator;
</#list>
<#if adapter.menuItems?has_content>
<#list adapter.menuItems as item>
<#if item.route?has_content>
<#assign routeSlug = item.route?lower_case?replace("[^a-z0-9]","",'r')>
<#list service.modules as m>
<#list m.aggregates as agg>
<#assign aggSlug = agg.name?lower_case?replace("[^a-z0-9]","",'r')>
<#if aggSlug == routeSlug>
import ${project.packageName}.${m.slug}.infra.in.ui.pages.${aggSlug}.${agg.name}CrudOrchestrator;
</#if>
</#list>
</#list>
</#if>
</#list>
</#if>

/**
 * Home page generated from UIAdapter: ${javaComment(adapter.name)}
 * Path: ${javaComment(adapter.path!'')}
 */
@Service
@Scope("prototype")
<#if idp??>
<#-- keycloak.js login for this app: one public client per app (provisioned by up.sh),
     named after the app path (or the service when the app lives at root) -->
<#assign pathSlug = (adapter.path!'')?replace("^/","",'r')?replace("[^a-z0-9-]","",'r')>
<#assign appClientId = pathSlug?has_content?then(pathSlug, service.name?lower_case?replace("[^a-z0-9]","-",'r'))>
</#if>
<#if ui??>
<#assign uiPath = (ui.path?has_content)?then(ui.path, (adapter.path)!'')>
@UI(<#if ui.indexHtmlPath?has_content || ui.frontendComponentPath?has_content>value = "${jstr(uiPath)}"<#if ui.indexHtmlPath?has_content>, indexHtmlPath = "${jstr(ui.indexHtmlPath)}"</#if><#if ui.frontendComponentPath?has_content>, frontendComponentPath = "${jstr(ui.frontendComponentPath)}"</#if><#else>"${jstr(uiPath)}"</#if>)
@Title("${jstr(adapter.title!ui.name)}")
<#else>
@UI("${jstr(adapter.path!'')}")
@Title("${jstr(adapter.title!service.name)}")
</#if>
<#-- where the menu goes; without it, or with AUTO, Mateu decides -->
<#assign variant = adapter.appVariant!"AUTO">
<#if variant != "AUTO">
@io.mateu.uidl.annotations.App(io.mateu.uidl.fluent.AppVariant.${(variant == "HAMBURGUER_MENU")?then("HAMBURGER_MENU", variant)})
</#if>
public class ${homeClassName!"Home"}<#if homePage??> extends ${homePage.className}</#if><#if idp?? || localPermissions> implements WidgetSupplier</#if> {
<#if scopeSelector??>

    /** The ${scopeSelector.label} the user works in: every screen reads and writes that one's rows. */
    @io.mateu.uidl.annotations.AppContext(label = "${scopeSelector.label?j_string}")
    ${scopeSelector.className} ${scopeSelector.field};
</#if>

<#if menuPages?? && menuPages?has_content>
<#list menuPages as pg>
    @Menu
<#if (pg.roles![])?has_content>
    ${eyesOnly(pg.roles)}
</#if>
<#if pg.relabel!false>
    @io.mateu.uidl.annotations.Label("${jstr(pg.label)}")
</#if>
    ${pg.className} ${pg.field};

</#list>
</#if>
<#if menuUseCases?? && menuUseCases?has_content>
<#list menuUseCases as pg>
    @Menu
<#if pg.roles?has_content>
    ${eyesOnly(pg.roles)}
</#if>
<#if pg.relabel!false>
    @io.mateu.uidl.annotations.Label("${jstr(pg.label)}")
</#if>
    ${pg.className} ${pg.field};

</#list>
</#if>
<#if adapter.menuItems?has_content>
<#list adapter.menuItems as item>
<#if item.route?has_content>
<#assign routeSlug = item.route?lower_case?replace("[^a-z0-9]","",'r')>
<#assign fieldName = item.label?lower_case?replace("[^a-z0-9]","_",'r')?replace("_+","_",'r')>
<#list service.modules as m>
<#list m.aggregates as agg>
<#assign aggSlug = agg.name?lower_case?replace("[^a-z0-9]","",'r')>
<#if aggSlug == routeSlug>
    @Menu
    ${agg.name}CrudOrchestrator ${fieldName};

</#if>
</#list>
</#list>
</#if>
</#list>
</#if>
<#list menuListings![] as listing>
    @Menu
<#if (listing.roles![])?has_content>
    ${eyesOnly(listing.roles)}
</#if>
    @io.mateu.uidl.annotations.Label("${jstr(listing.label)}")
    ${project.packageName}.${listing.moduleSlug}.infra.in.ui.pages.${listing.slug}.${listing.className} ${listing.field};

</#list>
<#list menuCruds![] as crud>
    @Menu
<#if (crud.roles![])?has_content>
    ${eyesOnly(crud.roles)}
</#if>
<#if crud.label?has_content>
    @io.mateu.uidl.annotations.Label("${jstr(crud.label)}")
</#if>
    ${crud.name}CrudOrchestrator ${crud.field};

</#list>
<#if administrationApp?has_content>
    /** Accounts, teams and what they may do: the Access service's own screens, through the gateway. */
    @Menu
    io.mateu.uidl.data.RemoteMenu ${administrationApp?replace("[^a-z0-9]","_",'r')}App = new io.mateu.uidl.data.RemoteMenu("/_${jstr(administrationApp)}").withLabel("<#if uiEs>Accesos<#else>Access</#if>").withPath("/${jstr(administrationApp)}");

</#if>
<#if !(menuPages?? && menuPages?has_content) && !(adapter.menuItems?has_content)>
    // TODO: add menu items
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
