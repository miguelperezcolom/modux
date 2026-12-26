package ${catalogPackage}.infra.in.ui;

import io.mateu.core.infra.declarative.orchestrators.crud.Crud;
import io.mateu.uidl.annotations.Label;
import io.mateu.uidl.annotations.Title;
import io.mateu.uidl.data.ListingData;
import io.mateu.uidl.data.NoFilters;
import io.mateu.uidl.data.SearchRequest;
import io.mateu.uidl.interfaces.HttpRequest;
import java.util.List;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

/** ${javaComment(table.title)} of the catalogue (read-only; the text box searches every column). */
@Service
@Scope("prototype")
@Title("${table.title?j_string}")
public class ${table.className} extends Crud<${table.className}.Row, ${table.className}.Row, ${table.className}.Row, NoFilters, ${table.className}.Row, String> {

    public record Row(
<#list table.columns as c>
            @Label("${c.label?j_string}") String ${c.name}<#sep>,</#sep>
</#list>
    ) {
        static Row of(String[] cells) {
            return new Row(<#list table.columns as c>cells[${c?index}]<#sep>, </#sep></#list>);
        }

        boolean matches(String text) {
            return text.isEmpty()<#list table.columns as c> || (${c.name} != null && ${c.name}.toLowerCase(java.util.Locale.ROOT).contains(text))</#list>;
        }
    }

    private static final List<Row> ROWS = CatalogData.rows("${jstr(table.id)}", ${table.columns?size}).stream().map(Row::of).toList();

    @Override
    public ListingData<Row> search(SearchRequest request, HttpRequest httpRequest) {
        var text = request.searchText() == null ? "" : request.searchText().toLowerCase(java.util.Locale.ROOT).strip();
        return ListingData.of(ROWS.stream().filter(row -> row.matches(text)).toList());
    }

    @Override public boolean readOnly() { return true; }
    @Override public boolean canView() { return false; }
    @Override public boolean canEdit() { return false; }
    @Override public boolean canCreate() { return false; }
    @Override public boolean canDelete() { return false; }
    @Override public boolean selectionEnabled() { return false; }

    @Override public Row view(String id, HttpRequest httpRequest) { throw readOnlyListing(); }
    @Override public Row edit(String id, HttpRequest httpRequest) { throw readOnlyListing(); }
    @Override public Row creationForm(HttpRequest httpRequest) { throw readOnlyListing(); }
    @Override public String create(HttpRequest httpRequest) { throw readOnlyListing(); }
    @Override public String save(HttpRequest httpRequest) { throw readOnlyListing(); }
    @Override public void deleteAllById(List<String> selectedIds, HttpRequest httpRequest) { throw readOnlyListing(); }

    private static UnsupportedOperationException readOnlyListing() {
        return new UnsupportedOperationException("${jstr(table.className)} is a read-only listing");
    }
}
