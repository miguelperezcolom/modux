package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DateRangesTest {

    static ModelFieldEntity field(String name, FieldDataType type) {
        return new ModelFieldEntity("f-" + name, name, true, type, null, false, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    @Test
    void aRangeIsItsTwoDates() {
        var model = new ModelEntity("m", "Tariff", List.of(field("code", FieldDataType.string),
                field("validity", FieldDataType.dateRange)), null, null);
        var expanded = DateRanges.expand(model);
        assertThat(expanded.fields()).extracting(ModelFieldEntity::name).containsExactly("code", "validityFrom", "validityTo");
        assertThat(expanded.fields().get(1).type()).isEqualTo(FieldDataType.date);
        assertThat(expanded.fields().get(1).label()).isEqualTo("validity (from)");
        assertThat(DateRanges.rangesOf(model)).extracting(ModelFieldEntity::name).containsExactly("validity");
        assertThat(DateRanges.expand(expanded)).isSameAs(expanded);
    }

    @Test
    void noOverlapRules() {
        assertThat(DateRanges.noOverlap("validity does not overlap within roomTypeId, ratePlanId"))
                .contains(new DateRanges.NoOverlap("validity", List.of("roomTypeId", "ratePlanId")));
        assertThat(DateRanges.noOverlap("stay must not overlap")).contains(new DateRanges.NoOverlap("stay", List.of()));
        assertThat(DateRanges.noOverlap("validity no overlap within a and b"))
                .contains(new DateRanges.NoOverlap("validity", List.of("a", "b")));
        assertThat(DateRanges.noOverlap("validityFrom <= validityTo")).isEmpty();
        assertThat(DateRanges.noOverlap(null)).isEmpty();
    }
}
