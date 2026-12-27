package io.mateu.modux.modeldrivengenerator.application.usecases.page;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;

import java.util.Locale;

/** The same page binding is used by Check and by direct generator callers. */
public final class PageBinding {
    private PageBinding() {}

    public static PageType resolve(PageEntity page, ModelStore store) {
        var label = "Page '" + page.name() + "' (" + page.id() + "): ";
        boolean model = page.modelId() != null && !page.modelId().isBlank();
        boolean aggregate = page.aggregateId() != null && !page.aggregateId().isBlank();
        PageType type;
        if (page.type() == null || page.type().isBlank()) {
            type = aggregate ? PageType.CRUD : model ? PageType.FORM : PageType.PAGE;
        } else {
            try {
                type = PageType.valueOf(page.type().strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                throw new IllegalArgumentException(label + "Unknown page type '" + page.type()
                        + "'. Choose PAGE, FORM, CRUD, DASHBOARD or WIZARD.", unknown);
            }
        }
        // A composed page renders its own component tree instead of a CRUD controller.
        if (page.content() != null && !page.content().isEmpty()) return type;
        if (type == PageType.CRUD && (!aggregate || store.findById(page.aggregateId(), AggregateEntity.class).isEmpty())) {
            throw new IllegalArgumentException(label + "A CRUD page needs an existing aggregateId. "
                    + "Choose FORM or PAGE for a model-backed page without an aggregate.");
        }
        if (model && store.findById(page.modelId(), ModelEntity.class).isEmpty()) {
            throw new IllegalArgumentException(label + "Choose an existing modelId for the page.");
        }
        return type;
    }

    /** A page that shows the fields of its model, with nothing drawn: a row of a listing can open it. */
    public static boolean modelForm(PageEntity page, ModelStore store) {
        if (page.modelId() == null || page.modelId().isBlank()) return false;
        var type = resolve(page, store);
        var fields = store.findById(page.modelId(), ModelEntity.class).map(ModelEntity::fields).orElse(null);
        return (type == PageType.FORM || type == PageType.PAGE)
                && fields != null && fields.stream().anyMatch(f -> f.basicType());
    }
}
