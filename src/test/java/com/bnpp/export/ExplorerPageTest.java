package com.bnpp.export;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The API explorer (static/backend-guide.html, a copy of the frontend in static/app, the flow texts in static/flows.js) is served
 * without signing in and may be framed by the application itself; the API stays closed.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExplorerPageTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_explorer", "group-tables.sql");
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theExplorerIsServedWithoutSigningIn() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("/backend-guide.html"));
        mockMvc.perform(get("/backend-guide.html")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("API explorer")));
        mockMvc.perform(get("/flows.js")).andExpect(status().isOk());
        mockMvc.perform(get("/app/index.html")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("tracker.js")))
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"));
        mockMvc.perform(get("/app/tracker.js")).andExpect(status().isOk());
        mockMvc.perform(get("/img/bnp-paribas.png")).andExpect(status().isOk());
    }

    @Test
    void theApiStaysClosed() throws Exception {
        mockMvc.perform(get("/api/lists")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/format-templates")).andExpect(status().isUnauthorized());
    }
}
