package io.mateu.modux.modeldrivengenerator.infra.in.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The guard of a server reachable beyond loopback (container behind a Service, an ingress, a LAN bind). */
class EditorApiGuardExposureTest {

    static final String TOKEN = "0123456789abcdef0123456789abcdef";
    static final List<String> LOOPBACK = List.of("localhost", "127.0.0.1", "[::1]");

    static EditorApiGuard guard(String token, List<String> hosts, String bind) {
        return new EditorApiGuard(token, true, hosts, List.of(), "/nonexistent", bind);
    }

    static MockHttpServletResponse call(EditorApiGuard guard, String path, String token) throws Exception {
        var req = new MockHttpServletRequest("GET", "/modux/editor" + path);
        req.setServerName("modux.example");
        if (token != null) req.addHeader(EditorApiGuard.HEADER, token);
        var res = new MockHttpServletResponse();
        guard.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void aLoopbackServerIsNotExposed() {
        assertThat(guard("", LOOPBACK, "127.0.0.1").exposed()).isFalse();
        assertThat(guard("", LOOPBACK, "::1").exposed()).isFalse();
    }

    @Test
    void anyHostOrANonLoopbackBindIsExposed() {
        assertThat(guard(TOKEN, List.of("*"), "127.0.0.1").exposed()).isTrue();
        assertThat(guard(TOKEN, List.of("modux.example"), "127.0.0.1").exposed()).isTrue();
        assertThat(guard(TOKEN, LOOPBACK, "0.0.0.0").exposed()).isTrue();
        assertThat(guard(TOKEN, LOOPBACK, "").exposed()).isTrue();
    }

    @Test
    void anExposedServerRefusesToStartWithoutAConfiguredToken() {
        assertThatThrownBy(() -> guard("", List.of("*"), "0.0.0.0"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MODUX_EDITOR_TOKEN");
        assertThatThrownBy(() -> guard("short", List.of("*"), "0.0.0.0"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("too short");
        assertThatThrownBy(() -> new EditorApiGuard(TOKEN, false, List.of("*"), List.of(), "/nonexistent", "0.0.0.0"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anExposedServerNeverHandsOutTheToken() throws Exception {
        var guard = guard(TOKEN, List.of("*"), "0.0.0.0");
        var res = call(guard, "/session", null);
        assertThat(res.getStatus()).isEqualTo(404);
        assertThat(res.getContentAsString()).doesNotContain(TOKEN);
    }

    @Test
    void anExposedServerRequiresTheTokenOnTheApi() throws Exception {
        var guard = guard(TOKEN, List.of("*"), "0.0.0.0");
        assertThat(call(guard, "/model", null).getStatus()).isEqualTo(401);
        assertThat(call(guard, "/model", "wrong").getStatus()).isEqualTo(401);
        assertThat(call(guard, "/model", TOKEN).getStatus()).isEqualTo(200);
        assertThat(call(guard, "/version", null).getStatus()).isEqualTo(200);
    }
}
