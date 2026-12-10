package com.bnpp.export;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The endpoints that read one page or one list at a time, so the screens stay fast with thousands of lists and
 * subscribers: each must give the same rows as the full endpoints it replaces. Data: group-tables.sql.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ListPagesTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_list_pages", "group-tables.sql");
    }

    @Autowired
    private MockMvc mockMvc;

    private static final String FIELDS = "[{\"sourceTable\":\"tg_person\",\"sourceColumn\":\"birth_year\",\"headerName\":\"birth_year\"}]";

    @Test
    void pagesGiveTheSameRowsAsTheFullEndpoints() throws Exception {
        // Alpha: v1 approved and in use, v2 waiting. Beta: v1 sent back to the maker. Gamma_1: v1 waiting.
        Number alpha = JsonPath.read(save("Alpha"), "$.familyId");
        Number alpha1 = JsonPath.read(asMaker(get("/api/format-templates/versions?familyId=" + alpha)), "$.versions[0].id");
        decide(alpha1, "approve");
        save("Alpha");
        Number beta1 = JsonPath.read(save("Beta"), "$.id");
        decide(beta1, "request-changes");
        save("Gamma_1");

        // ---- The sidebar's counts.
        assertEquals(Map.of("waiting", 2, "returned", 1), JsonPath.read(asMaker(get("/api/format-templates/counts")), "$"));
        assertEquals(0, (int) JsonPath.read(as("someone", get("/api/format-templates/counts")), "$.returned"), "only the maker's own lists");

        // ---- One row per list, by name, without columns.
        asMaker(post("/api/data-versions?familyId=" + alpha));
        String lists = asMaker(get("/api/lists"));
        assertEquals(List.of("Alpha", "Beta", "Gamma_1"), JsonPath.read(lists, "$.lists[*].name"));
        assertEquals(1, (int) JsonPath.read(lists, "$.lists[0].inUse.versionNumber"));
        assertEquals(List.of(2, 1, 1), JsonPath.read(lists, "$.lists[*].latest.versionNumber"));
        assertEquals(List.of("PENDING", "CHANGES_REQUESTED", "PENDING"), JsonPath.read(lists, "$.lists[*].latest.status"));
        assertEquals(List.of(1, 0, 0), JsonPath.read(lists, "$.lists[*].dataVersions"));
        assertEquals(1, (int) JsonPath.read(lists, "$.lists[0].newestData.number"));
        assertNull(JsonPath.read(lists, "$.lists[1].inUse"));
        assertNull(JsonPath.read(lists, "$.lists[1].newestData"));
        assertEquals(List.of("Gamma_1"), JsonPath.read(asMaker(get("/api/lists?q=_")), "$.lists[*].name"), "_ is a character, not a wildcard");
        assertEquals(List.of("Beta"), JsonPath.read(asMaker(get("/api/lists?q=BET")), "$.lists[*].name"));

        String listPage = asMaker(get("/api/lists?offset=1&limit=1"));
        assertEquals(3, (int) JsonPath.read(listPage, "$.total"));
        assertEquals(1, (int) JsonPath.read(listPage, "$.offset"));
        assertEquals(List.of("Beta"), JsonPath.read(listPage, "$.lists[*].name"));
        assertEquals(1, (int) JsonPath.read(asMaker(get("/api/lists?q=bet")), "$.total"), "the total counts the search, not every list");

        // ---- One list's versions, and pages of every version: the same rows as the full list.
        List<Map<String, Object>> all = JsonPath.read(asMaker(get("/api/format-templates/page?limit=100")), "$.templates");
        assertEquals(all.stream().filter(t -> alpha.equals(t.get("familyId"))).toList(),
                JsonPath.read(asMaker(get("/api/format-templates/versions?familyId=" + alpha)), "$.versions"));
        String alphaVersions = asMaker(get("/api/format-templates/versions?familyId=" + alpha + "&offset=1&limit=1"));
        assertEquals(2, (int) JsonPath.read(alphaVersions, "$.total"));
        assertEquals(1, (int) JsonPath.read(alphaVersions, "$.versions[0].versionNumber"));
        assertEquals(1, (int) JsonPath.read(alphaVersions, "$.inUse.versionNumber"));
        String newest = asMaker(get("/api/format-templates/versions?familyId=" + alpha + "&limit=1"));
        assertEquals(List.of(2), JsonPath.read(newest, "$.versions[*].versionNumber"), "the newest version only");
        assertEquals(1, (int) JsonPath.read(newest, "$.inUse.versionNumber"), "the version in use comes with it, though it is on another page");
        assertEquals(all, JsonPath.read(asMaker(get("/api/format-templates/page?limit=100")), "$.templates"));
        String second = asMaker(get("/api/format-templates/page?offset=2&limit=2"));
        assertEquals(4, (int) JsonPath.read(second, "$.total"));
        assertEquals(2, (int) JsonPath.read(second, "$.offset"));
        assertEquals(all.subList(2, 4), JsonPath.read(second, "$.templates"));
        assertEquals(List.of("Alpha", "Alpha"), JsonPath.read(asMaker(get("/api/format-templates/page?q=alp")), "$.templates[*].name"));

        // ---- Waiting versions with the version before each: Beta comes back, so its sent-back version is there too.
        save("Beta");
        String waiting = asMaker(get("/api/format-templates/waiting"));
        assertEquals(List.of("Alpha 1 APPROVED", "Alpha 2 PENDING", "Beta 1 CHANGES_REQUESTED", "Gamma_1 1 PENDING", "Beta 2 PENDING"),
                ((List<Map<String, Object>>) JsonPath.read(waiting, "$.templates")).stream()
                        .map(t -> t.get("name") + " " + t.get("versionNumber") + " " + t.get("status")).toList());
        assertEquals(3, (int) JsonPath.read(waiting, "$.total"), "the waiting versions, without their previous versions");
        String firstWaiting = asMaker(get("/api/format-templates/waiting?limit=1"));
        assertEquals(List.of("Alpha 1 APPROVED", "Alpha 2 PENDING"), ((List<Map<String, Object>>) JsonPath.read(firstWaiting, "$.templates")).stream()
                .map(t -> t.get("name") + " " + t.get("versionNumber") + " " + t.get("status")).toList(), "a page holds its version and the one before it");
        assertEquals(0, (int) JsonPath.read(asMaker(get("/api/format-templates/counts")), "$.returned"), "resubmitted");

        // ---- Subscribers: searched and paged in the database, with the same rows as the full list.
        subscriber("Sun", alpha, null);
        subscriber("Moon_2", alpha, null);
        subscriber("Star", alpha, "sftp://star.example/in");
        List<Map<String, Object>> subscribers = JsonPath.read(asMaker(get("/api/subscribers/page?limit=100")), "$.subscribers");
        assertEquals(List.of("Sun", "Moon_2", "Star"), subscribers.stream().map(s -> s.get("name")).toList());
        assertEquals(subscribers, JsonPath.read(asMaker(get("/api/subscribers/page?limit=100")), "$.subscribers"));
        String page = asMaker(get("/api/subscribers/page?offset=1&limit=1"));
        assertEquals(3, (int) JsonPath.read(page, "$.total"));
        assertEquals(subscribers.subList(1, 2), JsonPath.read(page, "$.subscribers"));
        assertEquals(List.of("Alpha", "Alpha", "Alpha"), JsonPath.read(asMaker(get("/api/subscribers/page?q=ALPHA")), "$.subscribers[*].templateName"),
                "a list name finds its subscribers");
        assertEquals(List.of("Moon_2"), JsonPath.read(asMaker(get("/api/subscribers/page?q=_")), "$.subscribers[*].name"));
        assertEquals(List.of("Star"), JsonPath.read(asMaker(get("/api/subscribers/page?q=example")), "$.subscribers[*].name"), "the endpoint is searched");
        assertEquals(List.of("Star"), JsonPath.read(asMaker(get("/api/subscribers/page?endpointStatus=PENDING")), "$.subscribers[*].name"));
        assertEquals(List.of("Sun", "Moon_2"), JsonPath.read(asMaker(get("/api/subscribers/page?active=true")), "$.subscribers[*].name"),
                "a new endpoint waits for approval, inactive");
        // The send page: the list's subscribers first, and every id with its number of files, to tick them all.
        Number alphaFamily = alpha;
        assertEquals(List.of("Sun", "Moon_2"), JsonPath.read(asMaker(get("/api/subscribers/page?active=true&familyId=" + alphaFamily)), "$.subscribers[*].name"));
        assertEquals(List.of(1, 1), JsonPath.read(asMaker(get("/api/subscribers/ids?active=true")), "$[*].files"));
        assertEquals(3, ((List<?>) JsonPath.read(asMaker(get("/api/subscribers/ids")), "$")).size());
    }

    private String save(String name) throws Exception {
        return asMaker(post("/api/format-templates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"fields\":" + FIELDS + "}"));
    }

    private void subscriber(String name, Number family, String endpoint) throws Exception {
        asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\",\"templateId\":" + family
                + (endpoint == null ? "" : ",\"cftEndpoint\":\"" + endpoint + "\"") + "}"));
    }

    private void decide(Number id, String action) throws Exception {
        mockMvc.perform(post("/api/format-templates/" + id + "/" + action).with(user("approver").roles("APPROVER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"Please add the birth year again.\"}")).andExpect(status().isOk());
    }

    private String asMaker(MockHttpServletRequestBuilder request) throws Exception {
        return as("maker", request);
    }

    private String as(String username, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(user(username).roles("MAKER"))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
