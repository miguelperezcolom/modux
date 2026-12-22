package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelFieldValidationType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;

import java.util.List;

/**
 * Money with currency (X-07). A {@code money} field is an amount; its {@code currencyField} names the
 * field with the currency code (a field of the model, shared by several amounts, or one the generator
 * adds next to it). The aggregate rounds the amount to its currency's scale on every change and fills
 * an empty currency with the caller's default one.
 */
public final class MoneyFields {

    private MoneyFields() {
    }

    public static boolean isMoney(ModelFieldEntity f) {
        return f != null && f.basicType() && f.type() == FieldDataType.money
                && !Boolean.TRUE.equals(f.collection());
    }

    public static boolean hasCurrency(ModelFieldEntity f) {
        return isMoney(f) && f.currencyField() != null && !f.currencyField().isBlank();
    }

    /** Whether the model must get the field the amount names as its currency. */
    public static boolean needsCompanion(ModelFieldEntity f) {
        return hasCurrency(f);
    }

    /** The currency field the generator adds next to an amount: text, three letters at most. */
    public static ModelFieldEntity companion(ModelFieldEntity amount) {
        var name = amount.currencyField().trim();
        var label = (amount.label() == null || amount.label().isBlank() ? amount.name() : amount.label()) + " (currency)";
        var size = new ModelFieldValidationEntity((amount.id() == null ? name : amount.id()) + "-currency-size",
                ModelFieldValidationType.Size, "max=3");
        return new ModelFieldEntity(amount.id() == null ? null : amount.id() + "-currency", name, true,
                FieldDataType.string, amount.modelId(), false, null, List.of(size), null, null, label,
                amount.priority(), false, null, null, false, null, amount.readOnly(), null, null, null);
    }

    /** The model's money amounts, in order. */
    public static List<ModelFieldEntity> amountsOf(ModelEntity model) {
        if (model == null || model.fields() == null) return List.of();
        return model.fields().stream().filter(MoneyFields::isMoney).toList();
    }
}
