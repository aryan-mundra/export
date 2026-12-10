package com.bnpp.export;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A List Owner only reviews: the Approvals calls are open to them, every List Manager feature is closed (403). */
@SpringBootTest
@AutoConfigureMockMvc
class OwnerAccessTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_owner_access", "group-tables.sql");
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theOwnerCanOnlyReview() throws Exception {
        // What the Approvals screen needs.
        for (String url : new String[]{"/api/format-templates/waiting", "/api/format-templates/counts",
                "/api/subscribers/page?endpointStatus=PENDING"}) {
            mockMvc.perform(get(url).with(user("approver").roles("APPROVER"))).andExpect(status().isOk());
        }
        // A decision on a version that does not exist is answered by the application (404), not refused.
        for (String action : new String[]{"approve", "reject", "request-changes"}) {
            mockMvc.perform(post("/api/format-templates/999999/" + action).with(user("approver").roles("APPROVER"))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"A reason that is long enough\"}"))
                    .andExpect(status().isNotFound());
        }

        // Everything else is for the List Manager.
        for (String url : new String[]{"/api/dashboard", "/api/lists", "/api/jobs", "/api/subscribers/page", "/api/subscribers/ids",
                "/api/subscribers/formats", "/api/format-templates/tables", "/api/format-templates/page", "/api/format-templates/versions?familyId=1",
                "/api/format-templates/1/xml", "/api/format-templates/1/csv", "/api/data-versions?familyId=1&limit=1", "/api/data-versions/1/xml",
                "/api/jobs/1"}) {
            mockMvc.perform(get(url).with(user("approver").roles("APPROVER"))).andExpect(status().isForbidden())
                    .andExpect(content().string("{\"message\":\"A List Owner can only approve, reject or request changes\"}"));
        }
        mockMvc.perform(post("/api/format-templates").with(user("approver").roles("APPROVER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"fields\":[]}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/format-templates/preview").with(user("approver").roles("APPROVER")).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/data-versions?familyId=1").with(user("approver").roles("APPROVER"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/data-versions/1/send").with(user("approver").roles("APPROVER")).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/subscribers").with(user("approver").roles("APPROVER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"S\"}")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/subscribers/1").with(user("approver").roles("APPROVER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"S\"}")).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/subscribers/1").with(user("approver").roles("APPROVER"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/jobs/1/files/1/retry").with(user("approver").roles("APPROVER"))).andExpect(status().isForbidden());

        // The List Manager is unchanged, and still cannot decide.
        mockMvc.perform(get("/api/lists").with(user("maker").roles("MAKER"))).andExpect(status().isOk());
        mockMvc.perform(post("/api/format-templates/1/approve").with(user("maker").roles("MAKER"))).andExpect(status().isForbidden())
                .andExpect(content().string("{\"message\":\"Only a List Owner can do that\"}"));
        // Not signed in: 401.
        mockMvc.perform(get("/api/format-templates/waiting")).andExpect(status().isUnauthorized());
    }
}
