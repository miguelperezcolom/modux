package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «support» example. */
class HostileSupportGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("src/test/resources/examples/support-store.yaml");
    }

    @Override
    String projectId() {
        return "support";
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
