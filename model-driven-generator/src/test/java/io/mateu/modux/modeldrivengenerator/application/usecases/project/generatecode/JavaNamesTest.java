package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JavaNamesTest {

    @Test
    void aNameThatIsNotAJavaIdentifierGetsOneAndAValidOneStaysAsItIs() {
        assertThat(JavaNames.safe("package")).isEqualTo("package_");
        assertThat(JavaNames.safe("x-rate-code")).isEqualTo("xRateCode");
        assertThat(JavaNames.safe("3dSecure")).isEqualTo("_3dSecure");
        assertThat(JavaNames.safe("arrivalDate")).isEqualTo("arrivalDate");
        assertThat(JavaNames.safe("record")).isEqualTo("record");
        assertThat(JavaNames.KEYWORDS).isEqualTo(io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ConflictRulesAccess.keywords());
    }
}
