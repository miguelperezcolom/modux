package io.mateu.modux.modeldrivengenerator.infra.in.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The editor API is guarded however its path is spelled: the guard judges the path the dispatcher
 * routes (decoded, without path parameters, dot segments resolved), not its raw form. Checked on
 * the embedded Tomcat with raw request lines, so no client normalizes the path first.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "modux.editor.token=test-token")
class EditorApiGuardPathTest {

    static {
        System.setProperty("modux.model-file",
                new File("../sample/hla-booking/model-driven-store.yaml").getAbsolutePath());
    }

    @LocalServerPort
    int port;

    @ParameterizedTest
    @ValueSource(strings = {
            "/modux/editor/model",
            "/modux/%65ditor/model",
            "/%6dodux/editor/model",
            "/modux/%2565ditor/model",
            "/modux;x/editor/model",
            "/modux/editor;x/model",
            "/modux/x/../editor/model",
            "/modux/./editor/model",
            "//modux//editor/model",
            "/modux/%65ditor;a=b/model",
    })
    void every_spelling_of_an_editor_path_needs_the_token(String path) throws IOException {
        var status = status(raw("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"));
        // refused by the guard, or not routed at all by Tomcat / the dispatcher: never served
        assertThat(status).as(path).isIn(400, 401, 404);
    }

    @Test
    void a_mutating_command_by_an_encoded_path_is_refused_without_the_token() throws IOException {
        var body = "{\"kind\":\"nope\"}";
        var status = status(raw("POST /modux/%65ditor/commands HTTP/1.1\r\nHost: evil.test\r\nContent-Type: application/json\r\n"
                + "Content-Length: " + body.length() + "\r\nConnection: close\r\n\r\n" + body));
        assertThat(status).isIn(401, 403);
    }

    @Test
    void the_token_still_opens_the_editor_api() throws IOException {
        var status = status(raw("GET /modux/editor/model HTTP/1.1\r\nHost: localhost\r\nX-Modux-Token: test-token\r\nConnection: close\r\n\r\n"));
        assertThat(status).isEqualTo(200);
    }

    @Test
    void the_path_is_normalized_as_the_dispatcher_routes_it() {
        assertThat(EditorApiGuard.normalizedPath(request("/modux/%65ditor/model"))).isEqualTo("/modux/editor/model");
        assertThat(EditorApiGuard.normalizedPath(request("/modux;jsessionid=1/editor/x"))).isEqualTo("/modux/editor/x");
        assertThat(EditorApiGuard.normalizedPath(request("/modux/a/../editor/x"))).isEqualTo("/modux/editor/x");
        assertThat(EditorApiGuard.normalizedPath(request("/modux/%252565ditor/x"))).isEqualTo("/modux/editor/x");
        assertThat(EditorApiGuard.normalizedPath(request("/a/b%20c"))).isEqualTo("/a/b c");
        // unreadable: the guard applies
        assertThat(EditorApiGuard.isEditorPath(request("/../modux/editor"))).isTrue();
        assertThat(EditorApiGuard.isEditorPath(request("/x%2Fy"))).isTrue();
        assertThat(EditorApiGuard.isEditorPath(request("/bad%zz"))).isTrue();
        // what is not the editor API is left alone
        assertThat(EditorApiGuard.isEditorPath(request("/index.html"))).isFalse();
        assertThat(EditorApiGuard.isEditorPath(request("/modux/editor-ui/app.js"))).isFalse();
    }

    private static MockHttpServletRequest request(String uri) {
        var r = new MockHttpServletRequest("GET", uri);
        r.setRequestURI(uri);
        return r;
    }

    private String raw(String request) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = socket.getInputStream();
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static int status(String response) {
        var line = response.lines().findFirst().orElse("");
        return Integer.parseInt(line.split(" ")[1]);
    }
}
