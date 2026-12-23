package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «checkout» example. */
class HostileSagaGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("../sample/patterns/saga/model-driven-store.yaml");
    }

    @Override
    String projectId() {
        return "checkout";
    }

    @Override
    int minimumInjected() {
        return 10;
    }

    @Override
    int minimumHolders() {
        return 1;
    }
}
