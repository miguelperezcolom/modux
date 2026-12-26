package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreBindingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreMode;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentTypeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEnvironmentConfigEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RoleEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Contents (files, images, videos kept in a content store): what the model says about them, as the
 * templates in {@code templates/content} read it. A {@code file} field with a {@code contentTypeId}
 * makes its bounded context keep contents; without one, a file field stays a plain text.
 */
@Service
@RequiredArgsConstructor
public class ContentSupport {

    /** The store of a content type that names none. */
    public static final String DEFAULT_STORE = "contents";
    /** Long enough for a reference with its file name percent-encoded. */
    public static final int REFERENCE_LENGTH = 2000;

    private static final Collection<String> PRODUCTION = List.of("prod", "production", "produccion", "live");

    final ModelStore repository;

    /** The fields of an aggregate that hold a content. */
    public List<ModelFieldEntity> fieldsOf(AggregateEntity aggregate) {
        // an event-sourced one keeps no row a content could belong to (the lint says so)
        if (isEventSourced(aggregate) || aggregate.modelId() == null) return List.of();
        return repository.findById(aggregate.modelId(), ModelEntity.class).map(ModelEntity::fields).orElse(List.of()).stream()
                .filter(ModelFieldEntity::holdsContent)
                .filter(f -> repository.findById(f.contentTypeId(), ContentTypeEntity.class).isPresent())
                .toList();
    }

    public static boolean isEventSourced(AggregateEntity aggregate) {
        return aggregate.eventSourcingEnabled()
                || (aggregate.persistenceType() != null && "EVENT_SOURCED".equals(aggregate.persistenceType().name()));
    }

    private List<AggregateEntity> ownersOf(BoundedContextEntity context) {
        return (context.aggregateIds() == null ? List.<String>of() : context.aggregateIds()).stream()
                .flatMap(id -> repository.findById(id, AggregateEntity.class).stream())
                .filter(a -> !fieldsOf(a).isEmpty()).toList();
    }

    private List<ContentTypeEntity> typesOf(BoundedContextEntity context) {
        var ids = new LinkedHashSet<String>();
        ownersOf(context).forEach(a -> fieldsOf(a).forEach(f -> ids.add(f.contentTypeId())));
        return ids.stream().map(id -> repository.findById(id, ContentTypeEntity.class).orElseThrow()).toList();
    }

    public boolean usedBy(BoundedContextEntity context) {
        return !ownersOf(context).isEmpty();
    }

    /** What the templates of a context read, or null when it keeps no contents. */
    public Map<String, Object> modelOf(BoundedContextEntity context, boolean scoped) {
        if (!usedBy(context)) return null;
        var model = new HashMap<String, Object>();
        model.put("types", typesOf(context).stream().map(this::typeMap).toList());
        model.put("stores", storesOf(List.of(context)));
        model.put("owners", ownersOf(context).stream().map(AggregateEntity::name).toList());
        model.put("scoped", scoped);
        return model;
    }

    private Map<String, Object> typeMap(ContentTypeEntity type) {
        var map = new HashMap<String, Object>();
        map.put("id", type.id());
        map.put("name", type.name() != null ? type.name() : type.id());
        map.put("store", storeName(type));
        var access = type.access();
        map.put("access", Map.of(
                "roles", access == null ? List.of() : roleNames(access.roleIds()),
                "groups", access == null ? List.of() : distinct(access.groups()),
                "permissions", access == null ? List.of() : distinct(access.permissions()),
                "scopes", access == null ? List.of() : distinct(access.scopes())));
        if (type.sharing() != null) {
            var sharing = new HashMap<String, Object>();
            sharing.put("roles", roleNames(type.sharing().roleIds()));
            sharing.put("maxDuration", type.sharing().maxDuration());
            sharing.put("maxUses", type.sharing().maxUses());
            map.put("sharing", sharing);
        }
        return map;
    }

    private static List<String> distinct(List<String> values) {
        return values.stream().distinct().toList();
    }

    /** An id that is no role stays as it is: it matches nobody, it never opens the content to everybody. */
    private List<String> roleNames(List<String> ids) {
        return ids.stream().map(id -> repository.findById(id, RoleEntity.class).map(RoleEntity::name)
                .filter(Objects::nonNull).orElse(id)).distinct().toList();
    }

    /** What the field's {@code @FileUpload} says. */
    public Map<String, Object> uploadOf(ModelFieldEntity field) {
        var type = repository.findById(field.contentTypeId(), ContentTypeEntity.class).orElseThrow();
        var map = new HashMap<String, Object>();
        map.put("typeId", type.id());
        map.put("accept", String.join(",", type.accept()));
        map.put("maxBytes", type.maxBytes());
        return map;
    }

    // ─── stores ──────────────────────────────────────────────────────────────

    /** The stores those contexts keep contents in, by the name their configuration has. */
    public List<String> storesOf(Collection<BoundedContextEntity> contexts) {
        return contexts.stream().flatMap(c -> typesOf(c).stream()).map(this::storeName).distinct().sorted().toList();
    }

    private String storeName(ContentTypeEntity type) {
        return type.contentStoreId() == null ? DEFAULT_STORE : storeName(type.contentStoreId());
    }

    private String storeName(String storeId) {
        var name = repository.findById(storeId, ContentStoreEntity.class).map(ContentStoreEntity::name).orElse(storeId);
        return slugOf(name);
    }

    /** The name of a store in the configuration; two stores must not share it (the lint says so). */
    public static String slugOf(String name) {
        var slug = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase().replaceAll("[^a-z0-9]", "");
        return slug.isEmpty() ? DEFAULT_STORE : slug;
    }

    /** The configuration of each store in local development: always one installed with the system. */
    public List<Map<String, Object>> localStores(Collection<String> stores, String projectSlug) {
        return stores.stream().map(s -> storeMap(s, projectSlug, null, true)).toList();
    }

    /**
     * The configuration of each store in an environment. One the model says nothing about is installed
     * with the system, like its database: the system works anywhere, and says so in the manifest.
     */
    public List<Map<String, Object>> storesIn(ProjectEnvironmentConfigEntity environment, Collection<String> stores,
                                              String projectSlug) {
        var bindings = new LinkedHashMap<String, ContentStoreBindingEntity>();
        for (var b : environment.contentStores() == null ? List.<ContentStoreBindingEntity>of() : environment.contentStores()) {
            bindings.put(b.contentStoreId() == null ? DEFAULT_STORE : storeName(b.contentStoreId()), b);
        }
        var out = new ArrayList<Map<String, Object>>();
        for (var store : stores) {
            var binding = bindings.get(store);
            out.add(storeMap(store, projectSlug, binding, binding == null || binding.mode() == ContentStoreMode.DEPLOYED));
        }
        return out;
    }

    private static Map<String, Object> storeMap(String store, String projectSlug, ContentStoreBindingEntity binding,
                                                boolean deployed) {
        var map = new HashMap<String, Object>();
        map.put("name", store);
        map.put("env", "MODUX_CONTENT_" + store.toUpperCase());
        map.put("deployed", deployed);
        map.put("bucket", binding != null && notBlank(binding.bucket()) ? binding.bucket() : projectSlug + "-" + store);
        map.put("region", binding != null && notBlank(binding.region()) ? binding.region() : null);
        map.put("endpoint", !deployed && notBlank(binding.endpoint()) ? binding.endpoint() : null);
        map.put("publicEndpoint", binding != null && notBlank(binding.publicEndpoint()) ? binding.publicEndpoint() : null);
        return map;
    }

    public static boolean isProduction(String environment) {
        return environment != null && PRODUCTION.contains(environment.toLowerCase());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
