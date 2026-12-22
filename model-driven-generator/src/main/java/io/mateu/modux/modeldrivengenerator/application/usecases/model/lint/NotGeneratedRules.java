package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ButtonGroupEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CustomCodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DocumentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EtlFlowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.McpGatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.TransformationEntity;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What the model can hold and the generator does nothing with: it looks like part of the system and
 * it is only documentation. Said out loud, with what to use instead when there is something. An
 * element that starts being generated leaves this list (and {@code not-generated.ts} in the editor).
 */
public final class NotGeneratedRules {

    private static final Map<Class<? extends Identifiable>, String> INSTEAD = new LinkedHashMap<>();

    static {
        INSTEAD.put(ApplicationEventEntity.class, "a domain event is published and can be listened to");
        INSTEAD.put(EtlFlowEntity.class, "a projection reads an external table or API, and a use case with a scheduler moves data out");
        INSTEAD.put(DocumentEntity.class, null);
        INSTEAD.put(TransformationEntity.class, "a mapping between two models is generated");
        INSTEAD.put(ButtonGroupEntity.class, "a button in the content of the page fires its use case");
        INSTEAD.put(CustomCodeEntity.class, "a Custom step of a use case gets a class of yours to fill in");
        INSTEAD.put(McpGatewayEntity.class, null);
    }

    private NotGeneratedRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        return elements.stream().filter(Objects::nonNull).filter(e -> INSTEAD.containsKey(e.getClass())).map(e -> {
            var type = e.getClass().getSimpleName().replaceFirst("Entity$", "");
            var instead = INSTEAD.get(e.getClass());
            var id = ((Identifiable) e).id();
            return new LintFinding("not-generated", LintSeverity.WARNING, type, id, nameOf(e, id),
                    "Nothing is generated for it: it is only documentation." + (instead == null ? "" : " Instead, " + instead + "."));
        }).toList();
    }

    private static String nameOf(Object element, String id) {
        try {
            var name = element.getClass().getMethod("name").invoke(element);
            return name == null ? id : String.valueOf(name);
        } catch (ReflectiveOperationException e) {
            return id;
        }
    }
}
