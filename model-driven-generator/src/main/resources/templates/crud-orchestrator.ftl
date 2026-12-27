<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign filterFields = aggregate.fields?filter(f -> f.name != "id" && (f.isEnum!false) && f.type != "Entity" && !(f.children!false))>
<#assign filtersType = filterFields?has_content?then(aggregate.name + "Filters", "NoFilters")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.in.ui.pages.${aggregate.name?lower_case};

<#list aggregate.rowActionUseCases![] as action>
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${action.slug}.${action.className}Command;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${action.slug}.${action.className}UseCase;
</#list>
<#if aggregate.deletePreview??>
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.deletePreview.slug}.${aggregate.deletePreview.className}Command;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.deletePreview.slug}.${aggregate.deletePreview.className}UseCase;
</#if>
import io.mateu.core.infra.declarative.orchestrators.crud.Crud;
import io.mateu.core.infra.declarative.orchestrators.crud.CrudAdapterHelper;
<#if aggregate.rowActionUseCases?has_content || aggregate.deletion??>
import io.mateu.uidl.annotations.Label;
import io.mateu.uidl.annotations.ListToolbarButton;
</#if>
import io.mateu.uidl.annotations.Title;
<#if filterFields?has_content>import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Filters;<#else>import io.mateu.uidl.data.NoFilters;</#if>
import io.mateu.uidl.data.ListingData;
import io.mateu.uidl.data.SearchRequest;
import io.mateu.uidl.interfaces.HttpRequest;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Row;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Scope("prototype")
@Title("${jstr(aggregate.title!(aggregate.name + 's'))}")
<#-- who may open it: a second line of defence; each read and each use case checks its own roles -->
<#if (aggregate.queryRoles![])?has_content>
${eyesOnly(aggregate.queryRoles)}
</#if>
public class ${aggregate.name}CrudOrchestrator extends Crud<
${aggregate.name}ViewModel,
${aggregate.name}ViewModel,
${aggregate.name}ViewModel,
${filtersType},
${aggregate.name}Row,
String
> {

final ${aggregate.name}CrudAdapter adapter;
<#-- with permissions of our own, the screen offers what the use case behind would let this person do -->
<#assign asked = localPermissions?then([["canCreate", aggregate.crudRoles.create], ["canEdit", aggregate.crudRoles.update], ["canDelete", aggregate.crudRoles.delete]], [])
        ?filter(o -> o[1]?has_content && !(o[0] == "canEdit" && (aggregate.behavioural!false)) && !(o[0] == "canDelete" && (aggregate.deletion?? || !(aggregate.deletable!true))) && !(o[0] == "canCreate" && !(aggregate.creatable!true)))>
<#assign grantable = asked?filter(o -> !o[1]?seq_contains("-"))>
<#if grantable?has_content>
final io.mateu.modux.permissions.PermissionCheck permissions;
</#if>
<#if aggregate.deletePreview??>
final ${aggregate.deletePreview.className}UseCase ${aggregate.deletePreview.fieldName}UseCase;
</#if>
<#list aggregate.rowActionUseCases![] as action>
final ${action.className}UseCase ${action.fieldName}UseCase;
</#list>
<#list aggregate.rowActionUseCases![] as action>

/** Row action from the model (rowActionForAggregateId): runs ${javaComment(action.className)} on each selected row. */
@ListToolbarButton<#if (action.confirm!"")?has_content>(confirm = "${jstr(action.confirm)}")</#if>
@Label("${jstr(action.title)}")
<#if (action.roles![])?has_content>
${eyesOnly(action.roles)}
</#if>
public io.mateu.uidl.data.Message ${action.fieldName}(java.util.List<${aggregate.name}Row> selection,
        HttpRequest httpRequest) {
    for (var row : selection) {
        ${action.fieldName}UseCase.handle(new ${action.className}Command(Long.valueOf(row.id())));
    }
    return new io.mateu.uidl.data.Message("${jstr(action.title)}: " + selection.size());
}
</#list>

<#if aggregate.deletion?? && (aggregate.deletable!true)>
<#assign deletes = (aggregate.deletion.title!"")?has_content?then(aggregate.deletion.title, uiEs?then("Eliminar", "Delete"))>
/** Deleting from the model (deletion): it says what it does and asks before doing it. */
@ListToolbarButton<#if !aggregate.deletePreview??>(confirm = "${jstr((aggregate.deletion.confirm!"")?has_content?then(aggregate.deletion.confirm, deletes + "?"))}")</#if>
@Label("${jstr(deletes)}")
<#if (aggregate.crudRoles.delete![])?has_content>
${eyesOnly(aggregate.crudRoles.delete)}
</#if>
<#if aggregate.deletePreview??>
public io.mateu.uidl.data.ConfirmDialog askToDelete(java.util.List<${aggregate.name}Row> selection, HttpRequest httpRequest) {
    var changes = new java.util.ArrayList<String>();
    for (var row : selection) {
        var answer = ${aggregate.deletePreview.fieldName}UseCase.handle(new ${aggregate.deletePreview.className}Command(row.id()));
<#list aggregate.deletePreview.answers as field>
        if (answer.${field}() != null) changes.add(String.valueOf(answer.${field}()));
</#list>
    }
    return io.mateu.uidl.data.ConfirmDialog.builder()
            .header("${jstr((aggregate.deletion.confirm!"")?has_content?then(aggregate.deletion.confirm, deletes + "?"))}")
            .content(new io.mateu.uidl.data.Text(String.join("\n\n", changes)))
            .confirmText("${jstr(deletes)}")
            .confirmActionId("action-on-row-deleteConfirmed")
            .canCancel(true)
            .build();
}

<#if (aggregate.crudRoles.delete![])?has_content>
${eyesOnly(aggregate.crudRoles.delete)}
</#if>
@io.mateu.uidl.annotations.Action
public io.mateu.uidl.data.Message deleteConfirmed(java.util.List<${aggregate.name}Row> selection, HttpRequest httpRequest) {
<#else>
public io.mateu.uidl.data.Message deleteChosen(java.util.List<${aggregate.name}Row> selection, HttpRequest httpRequest) {
</#if>
    adapter.deleteAllById(selection.stream().map(${aggregate.name}Row::id).toList(), httpRequest);
    return new io.mateu.uidl.data.Message("${jstr(deletes)}: " + selection.size());
}

/** The button above, instead of Mateu's own Delete. */
@Override
public boolean canDelete() {
return false;
}

</#if>
@Override
public ListingData<${aggregate.name}Row> search(SearchRequest request, HttpRequest httpRequest) {
return adapter.search(request.searchText(), filters(request), request.pageable(), httpRequest);
}

@Override
public String getIdFieldForRow() {
return "id";
}

@Override
public ${aggregate.name}ViewModel view(String id, HttpRequest httpRequest) {
return adapter.getView(id, httpRequest);
}

<#list asked as o>
@Override
public boolean ${o[0]}() {
<#if o[1]?seq_contains("-")>
return false; // nobody has been given a permission for it in the model
<#else>
var who = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
return <#list o[1] as key>permissions.grants(who, "${jstr(key)}")<#sep> || </#sep></#list>;
</#if>
}

</#list>
<#if !(aggregate.creatable!true)>
/** ${javaComment(aggregate.name)} is born in its use cases, not typed here. */
@Override
public boolean canCreate() {
return false;
}

</#if>
<#if !(aggregate.deletable!true)>
@Override
public boolean canDelete() {
return false;
}

</#if>
<#if aggregate.behavioural!false>
/** ${javaComment(aggregate.name)} changes through its operations, not by editing its fields. */
@Override
public boolean canEdit() {
return false;
}

</#if>
@Override
public ${aggregate.name}ViewModel edit(String id, HttpRequest httpRequest) {
return adapter.getEditor(id, httpRequest);
}

@Override
public ${aggregate.name}ViewModel creationForm(HttpRequest httpRequest) {
return adapter.getCreationForm(httpRequest);
}

@Override
public void deleteAllById(java.util.List<String> selectedIds, HttpRequest httpRequest) {
adapter.deleteAllById(selectedIds, httpRequest);
}

@Override
public String create(HttpRequest httpRequest) {
return CrudAdapterHelper.toView(httpRequest, ${aggregate.name}ViewModel.class).create(httpRequest);
}

@Override
public String save(HttpRequest httpRequest) {
var form = CrudAdapterHelper.toView(httpRequest, ${aggregate.name}ViewModel.class);
form.save(httpRequest);
return form.id();
}
}
