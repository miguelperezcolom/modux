<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${shellPackage}.infra.in.ui;

<#if density??>
import io.mateu.uidl.annotations.App;
import io.mateu.uidl.annotations.Density;
</#if>
import io.mateu.uidl.annotations.FavIcon;
import io.mateu.uidl.annotations.Logo;
import io.mateu.uidl.annotations.Menu;
import io.mateu.uidl.annotations.PageTitle;
import io.mateu.uidl.annotations.Title;
import io.mateu.uidl.annotations.UI;
import io.mateu.uidl.data.RemoteMenu;
<#if idp?? || (project.objective?? && project.objective?has_content)>
import io.mateu.uidl.data.Text;
</#if>
<#if idp??>
import io.mateu.uidl.data.Anchor;
import io.mateu.uidl.data.Popover;
import io.mateu.uidl.data.VerticalLayout;
import io.mateu.uidl.fluent.Component;
import io.mateu.uidl.interfaces.HttpRequest;
import io.mateu.uidl.interfaces.WidgetSupplier;
import java.util.ArrayList;
import java.util.List;

</#if>

@UI("")
<#if density??>
@App(density = Density.${density})
</#if>
@Title("${jstr(shell.title!shell.name)}")
@PageTitle("${jstr(shell.title!shell.name)}")
@FavIcon("/images/logo.svg")
@Logo("/images/logo.svg")
<#if idp??>
</#if>
public class ${shellClassName}Home<#if idp??> implements WidgetSupplier</#if> {

<#if resolvedServices?has_content>
<#list resolvedServices as svc>
<#if (svc.apps![])?size gt 1>
<#-- several apps in one service: one menu entry each, all through the service's gateway route -->
<#list svc.apps as app>
    @Menu
    RemoteMenu ${app.field} = new RemoteMenu("${jstr(app.route)}").withLabel("${app.label?j_string}").withPath("${jstr(app.path)}");

</#list>
<#else>
    @Menu
    RemoteMenu ${svc.name?lower_case?replace("[^a-z0-9]","_",'r')} = new RemoteMenu("${jstr(svc.route)}").withLabel("${jstr(svc.name)}").withPath("${jstr(svc.appPath)}");

</#if>
</#list>
<#if tasks!false>
    /** The person's tasks of the workflows (EventConductor's worklist), through the gateway. */
    @Menu
    RemoteMenu tareas = new RemoteMenu("/_forms").withLabel("<#if uiEs>Tareas<#else>Tasks</#if>");

</#if>
<#if administrationApp?has_content>
    /** Accounts, teams and what they may do: the Access service's own screens, through the gateway. */
    @Menu
    io.mateu.uidl.data.RemoteMenu ${administrationApp?replace("[^a-z0-9]","_",'r')}App = new io.mateu.uidl.data.RemoteMenu("/_${jstr(administrationApp)}").withLabel("<#if uiEs>Accesos<#else>Access</#if>").withPath("/${jstr(administrationApp)}");

</#if>
<#if catalogApp??>
    /** The IDP catalogue of the system (generated from the model, read-only), through the gateway. */
    @Menu
    RemoteMenu catalogo = new RemoteMenu("/_${jstr(catalogApp)}").withLabel("<#if uiEs>Catálogo<#else>Catalogue</#if>").withPath("/${jstr(catalogApp)}");

</#if>
<#else>
    // TODO: add RemoteMenu fields for each service
    // @Menu
    // RemoteMenu myService = new RemoteMenu("/_my-service").withLabel("My Service");
</#if>
<#if project.objective?? && project.objective?has_content>

    /** Default home: what this system is about (the model's project objective). */
    Text welcome = new Text("${project.objective?j_string}");
</#if>
<#if idp??>

    /** The user widget: who is logged in and a way out. */
    @Override
    public List<Component> widgets(HttpRequest httpRequest) {
        List<Component> widgets = new ArrayList<>();
        // who signed in at the identity provider: the system's own cookie carries it (ModuxAuthCookie)
        var who = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (who != null && who.isAuthenticated() && !"anonymousUser".equals(who.getPrincipal())) {
            widgets.add(Popover.builder()
                    .wrapped(Text.builder().text("<#if uiEs>Hola<#else>Hello</#if>, " + who.getName())
                            .style("margin-right: 20px;")
                            .build())
                    .content(VerticalLayout.builder().content(List.of(
                                    new Text("<#if uiEs>Usuario<#else>User</#if>: " + who.getName()),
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
