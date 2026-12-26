package io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PermissionEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The permissions a model declares, by context and by id. */
public record PermissionModel(Map<String, List<String>> byContext, Map<String, String> keyById) {

    public static final String CONTEXT = "[a-z][a-z0-9_-]*";
    public static final String NAME = "[a-z][a-z0-9_-]*(\\.[a-z0-9_-]+)*";

    public static PermissionModel of(Collection<BoundedContextEntity> boundedContexts) {
        var byContext = new LinkedHashMap<String, List<String>>();
        var keyById = new LinkedHashMap<String, String>();
        for (var bc : boundedContexts) {
            if (bc.permissionCatalog() == null || bc.permissionCatalog().permissions().isEmpty()) continue;
            var context = contextOf(bc);
            var names = byContext.computeIfAbsent(context, c -> new ArrayList<>());
            for (PermissionEntity p : bc.permissionCatalog().permissions()) {
                if (p.name() == null || p.name().isBlank()) continue;
                names.add(p.name());
                keyById.put(p.id(), context + ":" + p.name());
            }
        }
        return new PermissionModel(byContext, keyById);
    }

    /** What a bounded context is called in the tokens. */
    public static String contextOf(BoundedContextEntity bc) {
        var given = bc.permissionCatalog() == null ? null : bc.permissionCatalog().context();
        return given != null && !given.isBlank() ? given.trim() : bc.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** {@code sales:orders.cancel}, as the policies write it. */
    public Optional<String> key(String permissionId) {
        return Optional.ofNullable(permissionId == null ? null : keyById.get(permissionId));
    }

    /** The folder the lock lives in: the model's own, or the one of its single file. */
    public static Path folderOf(Path store) {
        return store == null ? null : Files.isDirectory(store) ? store : store.toAbsolutePath().getParent();
    }
}
