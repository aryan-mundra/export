package com.bnpp.export;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A new database: the module starts on empty ver_export_ tables and creates no rows (no users, no subscribers, no lists),
 * the removed endpoints are gone, and the backend serves no page.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FreshDatabaseTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_fresh");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void startingCreatesNoRows() {
        List<String> tables = jdbc.queryForList("SELECT table_name FROM user_tables WHERE table_name LIKE 'VER\\_EXPORT\\_%' ESCAPE '\\' ORDER BY table_name",
                String.class);
        assertEquals(14, tables.size(), tables.toString());
        for (String table : tables) {
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM \"" + table + "\"", Integer.class), table + " has rows after start-up");
        }
    }

    @Test
    void nobodyCanSignInUntilAUserIsAdded() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"maker\",\"password\":\"Regliss-maker\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theRemovedEndpointsAndThePageAreGone() throws Exception {
        mockMvc.perform(get("/api/auth/config")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/config").with(user("maker").roles("MAKER"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/system").with(user("maker").roles("MAKER"))).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/system/database").with(user("maker").roles("MAKER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"h2\"}")).andExpect(status().isNotFound());
        // The old page's own files are gone (/ is now the API explorer, see ExplorerPageTest).
        mockMvc.perform(get("/js/app.js").with(user("maker").roles("MAKER"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/css/app.css").with(user("maker").roles("MAKER"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/subscribers/page").with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andExpect(content().json("{\"total\":0,\"subscribers\":[]}"));
    }
}
