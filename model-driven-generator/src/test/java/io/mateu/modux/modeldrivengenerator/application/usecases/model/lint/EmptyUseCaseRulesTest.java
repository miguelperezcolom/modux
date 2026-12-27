package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EmptyUseCaseRulesTest {

    @Test
    void warnsOfWhatCanBeCalledAndDoesNothing() throws Exception {
        assertThat(check("exposedAsRest: true, outputModelId: m-quote")).singleElement()
                .satisfies(f -> assertThat(f.message()).contains("its result is empty"));
        assertThat(check("exposedAsRest: false, outputModelId: m-quote")).isEmpty();
        assertThat(check("exposedAsRest: true, steps: [{id: s, name: Quote it, type: Custom}]")).isEmpty();
    }

    private static List<LintFinding> check(String rest) throws Exception {
        return EmptyUseCaseRules.check(List.of(ModelYaml.reader().readValue("{id: uc-quote, name: Quote, " + rest + "}", UseCaseEntity.class)));
    }
}
