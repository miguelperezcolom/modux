package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «integraciones» example. */
class HostileIntegrationsGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("../sample/patterns/integraciones/model-driven-store.yaml");
    }

    @Override
    String projectId() {
        return "integraciones";
    }

    @Override
    int minimumInjected() {
        return 10;
    }

    @Override
    int minimumHolders() {
        return 3;
    }
}
