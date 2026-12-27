package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «apertura-cuentas» example. */
class HostileHumanProcessGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("../sample/patterns/proceso-humano/model-driven-store.yaml");
    }

    @Override
    String projectId() {
        return "apertura-cuentas";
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
