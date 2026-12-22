package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SearchRulesTest {

    @Test
    void a_search_looks_in_text_fields_of_its_rows() throws Exception {
        var books = ModelYaml.reader().readValue("""
                {id: m, name: Book, fields: [{name: title, basicType: true, type: string}, {name: pages, basicType: true, type: integer}]}
                """, ModelEntity.class);
        var queries = ModelYaml.reader().readValue("""
                {id: q, name: Books, operations: [{id: o, name: find, outputModelId: m, cardinality: Page,
                  searchFields: [{field: title, weight: HIGH}, {field: pages}, {field: author}]}]}
                """, QueryServiceEntity.class);

        assertThat(SearchRules.check(List.of(books, queries))).extracting(LintFinding::message).containsExactly(
                "Query 'find' searches in 'pages', which is not a text field of Book.",
                "Query 'find' searches in 'author', which is not a text field of Book.");
    }
}
