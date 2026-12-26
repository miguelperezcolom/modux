package io.mateu.modux.modeldrivengenerator.infra.out.persistence.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class RepositoryStoreOpenerCloneCommandTest {

    final Path dir = Path.of("/tmp/modux/checkouts/r1");

    @Test
    void clonesAnHttpsUrlAfterTheEndOfOptions() {
        assertThat(RepositoryStoreOpener.cloneCommand("https://github.com/acme/model.git", "main", dir))
                .containsExactly("git", "clone", "--branch=main", "--", "https://github.com/acme/model.git", dir.toString());
    }

    @Test
    void acceptsScpLikeSshUrlsAndNoBranch() {
        assertThat(RepositoryStoreOpener.cloneCommand("git@github.com:acme/model.git", " ", dir))
                .containsExactly("git", "clone", "--", "git@github.com:acme/model.git", dir.toString());
    }

    @Test
    void refusesAUrlThatGitWouldReadAsAnOption() {
        assertThatThrownBy(() -> RepositoryStoreOpener.cloneCommand("--upload-pack=touch /tmp/pwned", null, dir))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RepositoryStoreOpener.cloneCommand("ext::sh -c touch% /tmp/pwned", null, dir))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesABranchThatGitWouldReadAsAnOption() {
        assertThatThrownBy(() -> RepositoryStoreOpener.cloneCommand("https://github.com/acme/model.git", "--upload-pack=x", dir))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RepositoryStoreOpener.cloneCommand("https://github.com/acme/model.git", "main; rm -rf /", dir))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
