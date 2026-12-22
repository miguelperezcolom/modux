package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AccessPolicyExpressionTest {

    private static final Map<String, String> ROW = Map.of(
            "propertyId", "e.getPropertyId()", "status", "e.getStatus()", "owner", "e.getOwner()");

    private static String java(String expression) {
        return AccessPolicyExpression.toJava(expression, ROW).orElse(null);
    }

    @Test
    void aSubjectSideMatchesAnyOfItsValues() {
        assertThat(java("subject.propertyId == resource.propertyId"))
                .isEqualTo("subject(\"propertyId\").has(e.getPropertyId())");
        assertThat(java("resource.propertyId == subject.propertyId"))
                .isEqualTo("subject(\"propertyId\").has(e.getPropertyId())");
        assertThat(java("resource.propertyId in subject.properties"))
                .isEqualTo("subject(\"properties\").has(e.getPropertyId())");
    }

    @Test
    void rolesLiteralsEmptinessAndLogic() {
        assertThat(java("resource.status != 'DRAFT' or subject.hasRole('MANAGER')"))
                .isEqualTo("(!same(e.getStatus(), \"DRAFT\") || currentUser.hasRole(\"MANAGER\"))");
        assertThat(java("not (resource.owner is empty) and resource.owner == subject.username"))
                .isEqualTo("(!((blank(e.getOwner()))) && subject(\"username\").has(e.getOwner()))");
        assertThat(java("subject.regions is not empty")).isEqualTo("!subject(\"regions\").isEmpty()");
    }

    @Test
    void whatItDoesNotUnderstandIsNotTranslated() {
        assertThat(AccessPolicyExpression.toJava("resource.unknown == subject.x", ROW)).isEmpty();
        assertThat(AccessPolicyExpression.toJava("resource.status > 3", ROW)).isEmpty();
        assertThat(AccessPolicyExpression.toJava("resource.status in 'A'", ROW)).isEmpty();
        assertThat(AccessPolicyExpression.toJava("subject.propertyId", ROW)).isEmpty();
        assertThat(AccessPolicyExpression.toJava("", ROW)).isEmpty();
        assertThat(AccessPolicyExpression.toJava("lookup(x)", ROW)).isEmpty();
    }
}
