package io.mateu.modux.modeldrivengenerator.infra.in.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.File;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "modux.editor.token=test-token")
@AutoConfigureMockMvc
class EditorApiGuardTest {

    static {
        System.setProperty("modux.model-file",
                new File("../sample/hla-booking/model-driven-store.yaml").getAbsolutePath());
    }

    @Autowired MockMvc mvc;

    @Test
    void refusesARequestWithoutTheToken() throws Exception {
        mvc.perform(get("/modux/editor/model")).andExpect(status().isUnauthorized());
        mvc.perform(post("/modux/editor/commands").contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/modux/editor/model").header(EditorApiGuard.HEADER, "wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void acceptsARequestWithTheToken() throws Exception {
        mvc.perform(get("/modux/editor/model").header(EditorApiGuard.HEADER, "test-token"))
                .andExpect(status().isOk());
    }

    @Test
    void versionStaysOpenForHealthProbes() throws Exception {
        mvc.perform(get("/modux/editor/version")).andExpect(status().isOk());
    }

    @Test
    void sessionHandsTheTokenToSameOriginAndAllowedOriginsOnly() throws Exception {
        mvc.perform(get("/modux/editor/session")).andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("test-token"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/modux/editor/session").header("Origin", "http://localhost"))
                .andExpect(status().isOk());
        mvc.perform(get("/modux/editor/session").header("Origin", "http://localhost:5197"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5197"));
        mvc.perform(get("/modux/editor/session").header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesAForeignOriginEvenWithTheToken() throws Exception {
        mvc.perform(get("/modux/editor/model").header("Origin", "https://evil.example")
                        .header(EditorApiGuard.HEADER, "test-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void preflightFromAnAllowedOriginAllowsTheTokenHeader() throws Exception {
        mvc.perform(options("/modux/editor/commands").header("Origin", "http://modux-editor.localhost")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "x-modux-token,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://modux-editor.localhost"));
    }

    @Test
    void refusesARebindingHost() throws Exception {
        mvc.perform(get("/modux/editor/version").header("Host", "attacker.example"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/modux/editor/model").with(r -> {
                    r.setServerName("attacker.example");
                    return r;
                }).header(EditorApiGuard.HEADER, "test-token"))
                .andExpect(status().isForbidden());
    }
}
