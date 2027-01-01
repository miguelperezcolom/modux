package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Bind each generated worker to the exact source contracts in the same project generation. */
record PortableReferences(Set<String> publishers, Map<String, Map<String, String>> subscriptions) {
    static PortableReferences compile(Collection<PortableService> services) {
        var contracts = new HashMap<String, String>();
        for (var service : services) {
            if (service.operations().getFirst().get("durable") instanceof Map<?, ?> protocol) {
                contracts.put((String) protocol.get("namespace"), (String) protocol.get("contract"));
            }
        }
        var publishers = new HashSet<String>();
        var subscriptions = new HashMap<String, Map<String, String>>();
        for (var service : services) {
            var operation = service.operations().getFirst();
            if (!(operation.get("durable") instanceof Map<?, ?> protocol)) continue;
            var sources = new TreeMap<String, String>();
            for (var input : (Collection<?>) operation.get("inputs")) {
                if (!(input instanceof Map<?, ?> field) || !field.containsKey("referenceMaxAgeSeconds")) continue;
                var source = (String) field.get("referenceNamespace");
                if (!contracts.containsKey(source) || source.equals(protocol.get("namespace")))
                    throw new IllegalArgumentException("Generate both services for a remote reference");
                publishers.add(source);
                sources.put(source, contracts.get(source));
            }
            if (!sources.isEmpty()) subscriptions.put(service.slug(), sources);
        }
        return new PortableReferences(publishers, subscriptions);
    }
}
