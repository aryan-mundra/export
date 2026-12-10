package com.bnpp.export;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The settings of a subscriber: format, scope, mode, business line and region. */
@SpringBootTest
@AutoConfigureMockMvc
class SubscriberSettingsTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_subscriber_settings", "group-tables.sql");
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void settingsAreSavedValidatedAndKeptOnUpdate() throws Exception {
        String list = asMaker(post("/api/format-templates").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Settings list","fields":[{"sourceTable":"tg_person","sourceColumn":"birth_year","headerName":"birth_year"}]}"""));
        Number id = JsonPath.read(list, "$.id");
        Number family = JsonPath.read(list, "$.familyId");
        mockMvc.perform(post("/api/format-templates/" + id + "/approve").with(user("approver").roles("APPROVER"))).andExpect(status().isOk());

        String created = asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Fresh","formatType":"xml","scope":"pfa","exportMode":"delta","businessLine":" Retail ","region":"APAC","templateId":%d}""".formatted(family.longValue())));
        assertEquals("XML", JsonPath.read(created, "$.formatType"));
        assertEquals("PFA", JsonPath.read(created, "$.scope"));
        assertEquals("DELTA", JsonPath.read(created, "$.exportMode"));
        assertEquals("Retail", JsonPath.read(created, "$.businessLine"), "trimmed");
        Number subscriber = JsonPath.read(created, "$.id");

        String plain = asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Plain","templateId":%d}""".formatted(family.longValue())));
        assertEquals(List.of("XML", "ALL", "FULL"), List.of(JsonPath.read(plain, "$.formatType"), JsonPath.read(plain, "$.scope"), JsonPath.read(plain, "$.exportMode")),
                "what is not given gets the default");

        for (String bad : List.of("\"formatType\":\"PDF\"", "\"scope\":\"EVERYTHING\"", "\"exportMode\":\"SOMETIMES\"")) {
            mockMvc.perform(post("/api/subscribers").with(user("maker").roles("MAKER")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Bad\"," + bad + ",\"templateId\":" + family + "}")).andExpect(status().isBadRequest());
        }

        String updated = asMaker(put("/api/subscribers/" + subscriber).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Fresh\",\"scope\":\"ALL\",\"region\":\"EMEA\",\"templateId\":" + family + "}"));
        assertEquals("ALL", JsonPath.read(updated, "$.scope"));
        assertEquals("DELTA", JsonPath.read(updated, "$.exportMode"), "a mode that is not sent stays as it was");
        assertEquals("EMEA", JsonPath.read(updated, "$.region"));

        assertEquals(List.of("XML", "CSV"), JsonPath.read(asMaker(get("/api/subscribers/formats")), "$"));
        assertEquals(List.of("Fresh"), JsonPath.read(asMaker(get("/api/subscribers/page?q=emea")), "$.subscribers[*].name"), "search covers the region");
        String blank = asMaker(put("/api/subscribers/" + subscriber).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Fresh\",\"businessLine\":\"  \",\"region\":\"\",\"templateId\":" + family + "}"));
        assertEquals((Object) null, JsonPath.read(blank, "$.businessLine"), "a blank setting is stored as no value (Oracle stores '' as null)");
    }

    private String asMaker(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
