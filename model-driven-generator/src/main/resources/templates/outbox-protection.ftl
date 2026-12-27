package ${project.packageName}.infra.out.outbox;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public final class OutboxProtection {
    private final DataKeyring keys;

    public OutboxProtection(@Value("${r"${modux.outbox.keyring}"}") String keyring) {
        keys = new DataKeyring(keyring, "outbox");
    }

    private Object[] context(long id, String destination) {
        return new Object[] {"${jstr(service.id)}", Outbox.TABLE, id, destination};
    }

    String seal(long id, String destination, String payload, String caller) {
        return keys.seal(context(id, destination), payload, caller);
    }

    OutboxRelay.Pending open(long id, String destination, String stored, String caller) {
        try {
            if (caller != null) throw new IllegalArgumentException();
            String[] pair = keys.open(context(id, destination), stored);
            return new OutboxRelay.Pending(id, destination, pair[0], pair[1]);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Cannot authenticate outbox row " + id);
        }
    }

<#include "data-keyring.ftl">
}
