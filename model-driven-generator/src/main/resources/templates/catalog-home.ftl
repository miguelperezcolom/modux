package ${catalogPackage}.infra.in.ui;

import io.mateu.uidl.annotations.FavIcon;
import io.mateu.uidl.annotations.Label;
import io.mateu.uidl.annotations.Logo;
import io.mateu.uidl.annotations.Menu;
import io.mateu.uidl.annotations.PageTitle;
import io.mateu.uidl.annotations.Title;
import io.mateu.uidl.annotations.UI;
import io.mateu.uidl.data.Text;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

/** The catalogue's home: one menu entry per listing. */
@Service
@Scope("prototype")
@UI("${jstr(uiPath)}")
@Title("${project.name?j_string} — catalogue")
@PageTitle("${project.name?j_string} — catalogue")
@FavIcon("/images/logo.svg")
@Logo("/images/logo.svg")
public class CatalogHome {

<#list tables as table>
    @Menu
    @Label("${table.title?j_string}")
    ${table.className} ${table.id};

</#list>
    Text welcome = new Text("${intro?j_string}");
}
