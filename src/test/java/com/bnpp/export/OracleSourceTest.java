package com.bnpp.export;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Source tables as they are on Oracle in production: in another schema than the module's tables, created without quotes
 * (upper-case names in the catalog), with the default gs_ prefix, a CHAR key, decimal numbers, dates, blank text and a
 * CLOB larger than 32 KB.
 */
@SpringBootTest(properties = "export.source.table-prefix=gs_")
@AutoConfigureMockMvc
class OracleSourceTest {

    private static final String SOURCE = "t_oracle_src";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_oracle_app");
        OracleTestDatabase.sourceSchema(SOURCE, "t_oracle_app", "oracle-source-tables.sql");
        registry.add("export.source.schema", () -> SOURCE);
    }

    @Autowired
    private MockMvc mockMvc;

    private static final String FIELDS = """
            [{"sourceTable":"gs_org","sourceColumn":"name","headerName":"name"},
             {"sourceTable":"gs_org","sourceColumn":"rating","headerName":"rating"},
             {"sourceTable":"gs_org","sourceColumn":"founded","headerName":"founded"},
             {"sourceTable":"gs_org","sourceColumn":"notes","headerName":"notes"},
             {"sourceTable":"gs_org_alias","sourceColumn":"alias","headerName":"alias"}]""";

    @Test
    void upperCaseTablesInAnotherSchemaAreReadLikeAnyOther() throws Exception {
        // Only the GS_ tables, named in lower case as on the screens before; columns too, with their kinds.
        List<Map<String, Object>> tables = JsonPath.read(asMaker(get("/api/format-templates/tables")), "$");
        assertEquals(List.of("gs_org", "gs_org_alias"), tables.stream().map(t -> t.get("table")).toList());
        assertEquals(List.of("org", "org"), tables.stream().map(t -> t.get("group")).toList());
        String all = asMaker(get("/api/format-templates/tables"));
        assertEquals(List.of("org_code", "name", "rating", "founded", "notes"), JsonPath.read(all, "$[0].columns[*].name"));
        assertEquals(List.of("text", "text", "number", "date", "other"), JsonPath.read(all, "$[0].columns[*].kind"));

        // Filter choices: blank text is not a choice, numbers and dates read the same on every machine.
        assertEquals(List.of("Acme", "Beta"), values("gs_org", "name"));
        assertEquals(List.of("1.5", "1000", "2"), values("gs_org", "rating"));
        assertEquals(List.of("2019-05-01", "2020-01-31"), values("gs_org", "founded"));
        assertTrue(values("gs_org", "notes").contains("short note"), "a CLOB is offered by its first 1000 characters");

        // A filter on a NUMBER column, and on a related table joined on a CHAR key.
        assertEquals(1, ((Number) JsonPath.read(preview("rating", "[\"2\"]"), "$[0].total")).intValue());
        String acme = preview("alias", "[\"ACME\"]");
        assertEquals(1, ((Number) JsonPath.read(acme, "$[0].total")).intValue());
        assertEquals(List.of("A1"), JsonPath.read(acme, "$[0].rows[*].key"), "the CHAR key without its padding");
    }

    @Test
    void numbersDatesKeysAndLargeTextGoThroughVersionsAndFiles() throws Exception {
        String big = "x".repeat(40_000);
        OracleTestDatabase.update(SOURCE, "UPDATE GS_ORG SET NOTES = ? WHERE ORG_CODE = 'B2'", big);

        String saved = asMaker(post("/api/format-templates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Orgs\",\"fields\":" + FIELDS + "}"));
        Number id = JsonPath.read(saved, "$.id");
        Number family = JsonPath.read(saved, "$.familyId");
        mockMvc.perform(post("/api/format-templates/" + id + "/approve").with(user("approver").roles("APPROVER"))).andExpect(status().isOk());

        String taken = asMaker(post("/api/data-versions?familyId=" + family));
        assertEquals(3, ((Number) JsonPath.read(taken, "$.version.groups.org")).intValue());
        Number version = JsonPath.read(taken, "$.version.id");
        assertEquals(false, JsonPath.read(asMaker(post("/api/data-versions?familyId=" + family)), "$.created"),
                "unchanged data, the same fingerprint: no new version");

        String xml = download(get("/api/data-versions/" + version + "/xml"));
        assertTrue(xml.contains("<org org_code=\"A1\">"), "the CHAR key without padding: " + xml.substring(0, 600));
        assertTrue(xml.contains("<rating>1.5</rating>") && xml.contains("<rating>2</rating>") && xml.contains("<rating>1000</rating>"),
                "1.50 is 1.5, 2.00 is 2, 1000 is not 1E+3");
        assertTrue(xml.contains("<founded>2020-01-31</founded>") && xml.contains("<founded>2019-05-01T12:00</founded>"),
                "a DATE without a time is a date");
        assertTrue(xml.contains("<notes>" + big + "</notes>"), "a CLOB larger than 32 KB is stored and written whole");
        assertTrue(xml.indexOf("<alias>Acme Corp</alias>") < xml.indexOf("<org org_code=\"B2\">")
                && xml.indexOf("<alias>Beta Ltd</alias>") > xml.indexOf("<org org_code=\"B2\">"), "aliases under their own org");
        assertFalse(xml.contains("<name>   </name>") || xml.contains("<name></name>"), "blank values are left out");

        String records = asMaker(get("/api/data-versions/" + version + "/compare/" + version + "/records?group=org&change=ALL"));
        assertEquals(List.of("A1", "B2", "C3"), JsonPath.read(records, "$.records[*].key"));
    }

    private List<String> values(String table, String column) throws Exception {
        return JsonPath.read(asMaker(get("/api/format-templates/column-values?table=" + table + "&column=" + column)), "$.values");
    }

    private String preview(String column, String values) throws Exception {
        String fields = FIELDS.replace("\"headerName\":\"" + column + "\"", "\"headerName\":\"" + column + "\",\"filterValues\":" + values);
        return asMaker(post("/api/format-templates/preview").contentType(MediaType.APPLICATION_JSON).content("{\"fields\":" + fields + "}"));
    }

    private String asMaker(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String download(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult started = mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn();
        return mockMvc.perform(MockMvcRequestBuilders.asyncDispatch(started)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
