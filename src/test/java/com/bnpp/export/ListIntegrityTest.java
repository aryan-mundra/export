package com.bnpp.export;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the database itself guarantees about lists (ver_export_list and the constraints around it): one list per name
 * whatever its case, at most one version in use, version numbers never given twice, and history that points at rows
 * that exist. Data: group-tables.sql (see GroupFilterTest).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ListIntegrityTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_list_rules", "group-tables.sql");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private static final String FIELDS = "[{\"sourceTable\":\"tg_person\",\"sourceColumn\":\"birth_year\",\"headerName\":\"birth_year\"}]";

    @Test
    void aNameInAnyCaseIsTheSameList() throws Exception {
        String first = save("Daily names");
        String second = save("DAILY NAMES");
        assertEquals((Number) JsonPath.read(first, "$.familyId"), JsonPath.read(second, "$.familyId"));
        assertEquals(2, ((Number) JsonPath.read(second, "$.versionNumber")).intValue());
        assertEquals("Daily names", JsonPath.read(second, "$.name"), "the list keeps the name it was created with");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ver_export_list WHERE LOWER(name) = 'daily names'", Integer.class));
    }

    @Test
    void approvingANewerVersionPutsTheOlderOneOutOfUse() throws Exception {
        Number v1 = JsonPath.read(save("Approved twice"), "$.id");
        approve(v1);
        String saved = save("Approved twice");
        Number v2 = JsonPath.read(saved, "$.id");
        Number family = JsonPath.read(saved, "$.familyId");
        approve(v2);
        assertEquals(List.of(v2.intValue()), jdbc.queryForList(
                "SELECT id FROM ver_export_template WHERE family_id = ? AND active = 1", Integer.class, family));
        // The database refuses a second version in use, whatever the code does.
        assertThrows(Exception.class, () -> jdbc.update("UPDATE ver_export_template SET active = 1 WHERE id = ?", v1));
    }

    @Test
    void twoTakesAtOnceStoreOneVersion() throws Exception {
        String saved = save("Taken twice");
        approve(JsonPath.read(saved, "$.id"));
        Number family = JsonPath.read(saved, "$.familyId");
        CountDownLatch start = new CountDownLatch(1);
        Callable<String> take = () -> {
            start.await();
            return asMaker(post("/api/data-versions?familyId=" + family));
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> takes = List.of(pool.submit(take), pool.submit(take));
            start.countDown();
            List<Boolean> created = new ArrayList<>();
            List<Integer> versions = new ArrayList<>();
            for (Future<String> result : takes) {
                created.add(JsonPath.read(result.get(), "$.created"));
                versions.add(((Number) JsonPath.read(result.get(), "$.version.id")).intValue());
            }
            assertEquals(1, created.stream().filter(Boolean::booleanValue).count(), "one take stores the version: " + created);
            assertEquals(versions.get(0), versions.get(1), "both answer with the same version");
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ver_export_data_version WHERE family_id = ?", Integer.class, family));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void historyPointsAtRowsThatExist() {
        assertThrows(Exception.class, () -> jdbc.update("INSERT INTO ver_export_subscriber (name, active, template_family_id) VALUES ('Nobody', 1, 987654)"),
                "a subscriber of a list that does not exist");
        assertThrows(Exception.class, () -> jdbc.update("INSERT INTO ver_export_template (family_id, name, version_number, active, status, created_by, "
                + "created_by_name) VALUES (987654, 'Orphan', 1, 0, 'PENDING', 'maker', 'Maker')"), "a version of a list that does not exist");
    }

    private String save(String name) throws Exception {
        return asMaker(post("/api/format-templates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"fields\":" + FIELDS + "}"));
    }

    private void approve(Number id) throws Exception {
        mockMvc.perform(post("/api/format-templates/" + id + "/approve").with(user("approver").roles("APPROVER"))).andExpect(status().isOk());
    }

    private String asMaker(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
