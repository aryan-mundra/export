package com.bnpp.export;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole flow on table groups (the groups are discovered from the foreign keys of group-tables.sql): the group tables
 * offered, a preview per group, saving and approving a list, its XML, data versions, Synthesis between two versions,
 * a subscriber, and sending a version to it (file delivered, archived, in History).
 */
@SpringBootTest
@AutoConfigureMockMvc
class GroupExportFlowTest {

    @Value("${export.storage.directory:data/exports}")
    private String storageDirectory;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        OracleTestDatabase.schema(registry, "t_group_flow", "group-tables.sql");
    }

    private static final String FIELDS = """
            [{"sourceTable":"tg_person","sourceColumn":"birth_year","headerName":"birth_year"},
             {"sourceTable":"tg_person_name","sourceColumn":"first_name","headerName":"first_name"},
             {"sourceTable":"tg_person_address","sourceColumn":"city","headerName":"city"},
             {"sourceTable":"tg_address_country","sourceColumn":"country","headerName":"country"},
             {"sourceTable":"tg_entity_code","sourceColumn":"code","headerName":"code"}]""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void groupsFromForeignKeysToDeliveredFile() throws Exception {
        // ---- The groups discovered from the foreign keys: one per root table (by name), related tables level by level.
        List<Map<String, Object>> tables = JsonPath.read(asMaker(get("/api/format-templates/tables")), "$");
        assertEquals(List.of("tg_entity", "tg_entity_code", "tg_person", "tg_person_address", "tg_person_name", "tg_address_country"),
                tables.stream().map(t -> t.get("table")).toList(), "2 tables of tg_entity and 4 of tg_person; no ver_export_ table");
        assertEquals(List.of("entity", "entity", "person", "person", "person", "person"), tables.stream().map(t -> t.get("group")).toList(),
                "group names are the root table names without the shared prefix tg_");
        assertEquals(true, tables.get(2).get("root"));
        assertEquals("person_id", tables.get(2).get("groupKey"));
        assertEquals("addr_fk", tables.get(5).get("keyColumn"));
        assertEquals("tg_person_address.address_no", tables.get(5).get("joinsTo"));
        assertEquals("ent_ref", tables.get(1).get("keyColumn"));

        // ---- One preview per group: the key, and related values "; "-separated.
        String preview = asMaker(post("/api/format-templates/preview").contentType(MediaType.APPLICATION_JSON).content("{\"fields\":" + FIELDS + "}"));
        assertEquals(List.of("person", "entity"), JsonPath.read(preview, "$[*].group"), "groups in the order the columns first use them");
        assertEquals(2, ((Number) JsonPath.read(preview, "$[0].total")).intValue());
        assertEquals(List.of("1970", "John; Johnny", "London; Paris", "GB; FR"), JsonPath.read(preview, "$[0].rows[0].values"));
        assertEquals(List.of("ISIN1; ISIN2"), JsonPath.read(preview, "$[1].rows[0].values"));

        // ---- Saving adds each group's key; only a List Owner approves, with a reason for sending back.
        String saved = asMaker(post("/api/format-templates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Groups list\",\"fields\":" + FIELDS + "}"));
        assertEquals(List.of("person_id", "birth_year", "first_name", "city", "country", "entity_id", "code"),
                JsonPath.read(saved, "$.fields[*].headerName"));
        Number listVersion = JsonPath.read(saved, "$.id");
        Number family = JsonPath.read(saved, "$.familyId");
        mockMvc.perform(post("/api/format-templates/" + listVersion + "/approve").with(user("maker").roles("MAKER"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/format-templates/" + listVersion + "/request-changes").with(user("approver").roles("APPROVER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"short\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/format-templates/" + listVersion + "/approve").with(user("approver").roles("APPROVER"))).andExpect(status().isOk());

        // ---- The list's XML: groups in column order, related rows repeated (no wrapper), row ids as attributes.
        String xml = download(get("/api/format-templates/" + listVersion + "/xml"));
        assertTrue(xml.contains("""
                    <person person_id="1">
                      <birth_year>1970</birth_year>
                      <person_address address_no="10">
                        <city>London</city>
                        <address_country id="1">
                          <country>GB</country>
                        </address_country>
                      </person_address>
                      <person_address address_no="11">
                        <city>Paris</city>
                        <address_country id="2">
                          <country>FR</country>
                        </address_country>
                      </person_address>
                      <person_name name_id="1">
                        <first_name>John</first_name>
                      </person_name>
                      <person_name name_id="2">
                        <first_name>Johnny</first_name>
                      </person_name>
                    </person>
                """), xml);
        assertTrue(xml.indexOf("<persons count=\"2\">") < xml.indexOf("<entities count=\"1\">"), xml);
        assertTrue(xml.contains("<Export list=\"Groups list\" listVersion=\"1\" generatedAt=\"") && xml.contains("records=\"3\">"), xml);

        // ---- Data versions: unchanged data reuses the newest version.
        String v1 = asMaker(post("/api/data-versions?familyId=" + family));
        assertEquals(true, JsonPath.read(v1, "$.created"));
        assertEquals(2, ((Number) JsonPath.read(v1, "$.version.groups.person")).intValue());
        Number first = JsonPath.read(v1, "$.version.id");
        assertEquals(false, JsonPath.read(asMaker(post("/api/data-versions?familyId=" + family)), "$.created"));

        jdbc.execute("UPDATE tg_person_address SET city = 'Lyon' WHERE address_no = 11");  // a row with an id changes
        jdbc.execute("DELETE FROM tg_person_name WHERE name_id = 2");                     // Johnny removed
        jdbc.execute("INSERT INTO tg_person_name VALUES (4, 2, 'Mary')");                 // a name added to person 2
        jdbc.execute("UPDATE tg_person SET birth_year = 1971 WHERE person_id = 1");       // a root value changes
        jdbc.execute("INSERT INTO tg_person VALUES (3, 1990)");                           // a new person
        String v2 = asMaker(post("/api/data-versions?familyId=" + family));
        assertEquals(2, ((Number) JsonPath.read(v2, "$.version.number")).intValue());
        Number second = JsonPath.read(v2, "$.version.id");
        // Only what changed is written: both persons changed and one was added; the entity is the same record row.
        assertEquals(6, records(family, null), "3 records of version 1, plus 2 changed and 1 added in version 2");
        assertEquals(4, records(family, "end_version IS NULL"), "the 4 records of the newest version");

        // ---- Synthesis between the two versions.
        String base = "/api/data-versions/" + second + "/compare/" + first;
        String summary = asMaker(get(base + "/summary"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ver_export_synthesis WHERE after_version_id = ? AND before_version_id = ?",
                Integer.class, second, first), "the summary is saved once worked out");
        assertEquals(summary, asMaker(get(base + "/summary")), "and given again as saved");
        assertEquals(List.of(1, 0, 2, 0), List.of(JsonPath.read(summary, "$.groups[0].added"), JsonPath.read(summary, "$.groups[0].removed"),
                JsonPath.read(summary, "$.groups[0].changed"), JsonPath.read(summary, "$.groups[0].unchanged")));
        assertEquals(1, ((Number) JsonPath.read(summary, "$.groups[1].unchanged")).intValue());
        assertEquals(List.of("tg_person", "tg_person_address", "tg_person_name", "tg_address_country"), JsonPath.read(summary, "$.groups[0].tables[*].table"));
        assertEquals(List.of(1, 1, 2, 0), JsonPath.read(summary, "$.groups[0].tables[*].records"));
        assertEquals(List.of(0, 0, 1, 0), JsonPath.read(summary, "$.groups[0].tables[*].rowsAdded"));
        assertEquals(List.of(0, 0, 1, 0), JsonPath.read(summary, "$.groups[0].tables[*].rowsRemoved"));
        assertEquals(List.of(1, 1, 0, 0), JsonPath.read(summary, "$.groups[0].tables[*].valuesChanged"));
        String records = asMaker(get(base + "/records?group=person"));
        assertEquals(List.of("1", "2", "3"), JsonPath.read(records, "$.records[*].key"));
        assertEquals(List.of("CHANGED", "CHANGED", "ADDED"), JsonPath.read(records, "$.records[*].change"));
        assertEquals("birth_year changed · person_addresses: 1 value changed · person_names: 1 removed", JsonPath.read(records, "$.records[0].summary"));
        assertEquals(1, ((Number) JsonPath.read(asMaker(get(base + "/records?group=person&change=ADDED")), "$.total")).intValue());
        assertEquals(3, ((Number) JsonPath.read(records, "$.total")).intValue(), "total from the saved summary");
        assertEquals(1, ((Number) JsonPath.read(asMaker(get(base + "/records?group=person&q=3")), "$.total")).intValue(), "counted with a search text");
        List<Map<String, Object>> differences = JsonPath.read(asMaker(get(base + "/record?group=person&key=1")), "$.differences");
        assertTrue(differences.stream().anyMatch(d -> "person_address 11".equals(d.get("path")) && "Paris".equals(d.get("before"))
                && "Lyon".equals(d.get("after"))), differences.toString());
        assertTrue(differences.stream().anyMatch(d -> "ROW_REMOVED".equals(d.get("kind")) && String.valueOf(d.get("before")).contains("Johnny")),
                differences.toString());
        String stored = download(get("/api/data-versions/" + first + "/xml"));
        assertTrue(stored.contains("<city>Paris</city>") && !stored.contains("Lyon"), "a stored version keeps its data");

        // ---- A subscriber of the list, and sending version 2 to it.
        String subscriber = asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"SUN\",\"templateId\":" + family + "}"));
        Number subscriberId = JsonPath.read(subscriber, "$.id");
        String review = asMaker(post("/api/data-versions/" + second + "/send/review").contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertEquals(List.of(subscriberId.intValue()), JsonPath.read(review, "$.defaultSubscribers"), "the list's subscribers by default");
        assertEquals(List.of(4), JsonPath.read(review, "$.subscribers[*].records"), "3 persons and 1 entity");
        String token = JsonPath.read(review, "$.reviewToken");
        mockMvc.perform(post("/api/data-versions/" + second + "/send").with(user("maker").roles("MAKER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subscriberIds\":[" + subscriberId + "],\"reviewToken\":\"stale\"}")).andExpect(status().isConflict());
        Number jobId = JsonPath.read(asMaker(post("/api/data-versions/" + second + "/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subscriberIds\":[" + subscriberId + "],\"reviewToken\":\"" + token + "\"}")), "$.id");
        String job = awaitFinished(jobId);
        assertEquals("COMPLETED", JsonPath.read(job, "$.status"), job);
        assertEquals(2, ((Number) JsonPath.read(job, "$.dataVersionNumber")).intValue());
        assertEquals(List.of("COMPLETED"), JsonPath.read(job, "$.subscribers[*].status"));
        assertEquals(List.of(4), JsonPath.read(job, "$.subscribers[*].records"));
        String archive = JsonPath.read(job, "$.subscribers[0].archiveFileName");
        assertTrue(archive != null && archive.endsWith(".xml"), "the delivered file is archived as proof");
        Number fileId = JsonPath.read(job, "$.subscribers[0].id");
        String sent = mockMvc.perform(get("/api/jobs/" + jobId + "/files/" + fileId).with(user("maker").roles("MAKER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(sent.contains("<city>Lyon</city>") && sent.contains("dataVersion=\"2\""), sent);
        assertEquals("MATCH", JsonPath.read(asMaker(post("/api/jobs/" + jobId + "/files/" + fileId + "/proof")), "$.result"));

        // ---- History and dashboard.
        String history = asMaker(get("/api/jobs?q=groups"));
        assertEquals(1, ((Number) JsonPath.read(history, "$.total")).intValue());
        assertEquals(List.of(4), JsonPath.read(history, "$.jobs[*].totalRecords"));
        assertEquals(1, ((Number) JsonPath.read(asMaker(get("/api/dashboard")), "$.successfulJobs")).intValue());
        assertFalse(asMaker(get("/api/subscribers/page")).contains("\"lastFileName\":null"), "the subscriber shows its last file");

        // ---- A send to two subscribers: the file is built once, and each receives the same bytes as the version's XML.
        Number secondSubscriber = JsonPath.read(asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"MOON\",\"templateId\":" + family + "}")), "$.id");
        String both = asMaker(post("/api/data-versions/" + second + "/send/review").contentType(MediaType.APPLICATION_JSON).content("{}"));
        String bothToken = JsonPath.read(both, "$.reviewToken");
        Number twoFilesJob = JsonPath.read(asMaker(post("/api/data-versions/" + second + "/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subscriberIds\":[" + subscriberId + "," + secondSubscriber + "],\"reviewToken\":\"" + bothToken + "\"}")), "$.id");
        String twoFiles = awaitFinished(twoFilesJob);
        assertEquals(List.of("COMPLETED", "COMPLETED"), JsonPath.read(twoFiles, "$.subscribers[*].status"), twoFiles);
        // One page of a send's files and audit lines, and only the failed ones.
        String firstFile = asMaker(get("/api/jobs/" + twoFilesJob + "?limit=1&auditLimit=1"));
        assertEquals(2, ((Number) JsonPath.read(firstFile, "$.fileTotal")).intValue());
        assertEquals(1, ((List<?>) JsonPath.read(firstFile, "$.subscribers")).size());
        assertEquals(1, ((List<?>) JsonPath.read(firstFile, "$.audits")).size());
        assertTrue(((Number) JsonPath.read(firstFile, "$.auditTotal")).intValue() > 1, "the audit trail has more lines than the page");
        String secondFile = asMaker(get("/api/jobs/" + twoFilesJob + "?offset=1&limit=1"));
        assertEquals(1, ((Number) JsonPath.read(secondFile, "$.fileOffset")).intValue());
        assertEquals(List.of("MOON"), JsonPath.read(secondFile, "$.subscribers[*].subscriberName"));
        assertEquals(0, ((Number) JsonPath.read(asMaker(get("/api/jobs/" + twoFilesJob + "?status=FAILED")), "$.fileTotal")).intValue());
        // Data versions come a page at a time, newest first.
        String versionPage = asMaker(get("/api/data-versions?familyId=" + family + "&limit=1"));
        assertEquals(2, ((Number) JsonPath.read(versionPage, "$.total")).intValue());
        assertEquals(List.of(2), JsonPath.read(versionPage, "$.versions[*].number"));
        assertEquals(List.of(1), JsonPath.read(asMaker(get("/api/data-versions?familyId=" + family + "&offset=1&limit=1")), "$.versions[*].number"));
        String expected = download(get("/api/data-versions/" + second + "/xml"));
        for (Number file : JsonPath.<List<Number>>read(twoFiles, "$.subscribers[*].id")) {
            String delivered = mockMvc.perform(get("/api/jobs/" + twoFilesJob + "/files/" + file).with(user("maker").roles("MAKER")))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertEquals(expected, delivered);
        }
        try (Stream<Path> left = Files.walk(Path.of(storageDirectory))) {
            assertEquals(List.of(), left.filter(path -> path.toString().endsWith(".part")).toList(), "the send's shared file is removed");
        }

        // ---- CSV: a ZIP with one file per group and one per related table, linked back by the group's key.
        Map<String, String> csv = unzip(downloadBytes(get("/api/data-versions/" + second + "/csv")));
        assertEquals(List.of("entity.csv", "entity_entity_code.csv", "person.csv", "person_address_country.csv", "person_person_address.csv", "person_person_name.csv"),
                csv.keySet().stream().sorted().toList());
        assertTrue(csv.get("person.csv").startsWith("person_id,birth_year\r\n1,1971\r\n2,\r\n3,1990\r\n"), csv.get("person.csv"));
        assertTrue(csv.get("person_person_address.csv").contains("1,10,London\r\n") && csv.get("person_person_address.csv").contains("1,11,Lyon\r\n"),
                csv.get("person_person_address.csv"));
        assertTrue(csv.get("entity_entity_code.csv").contains("E1,") && csv.get("entity_entity_code.csv").contains("ISIN2"));
        assertEquals(csv, unzip(downloadBytes(get("/api/format-templates/" + listVersion + "/csv"))), "the list's live data holds the same");

        // A subscriber receiving both formats gets one XML file and one ZIP, each delivered and archived.
        Number bothFormats = JsonPath.read(asMaker(post("/api/subscribers").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"SUN-CSV\",\"formatType\":\"XML,CSV\",\"templateId\":" + family + "}")), "$.id");
        assertEquals(List.of("XML", "CSV"), JsonPath.read(asMaker(get("/api/subscribers/formats")), "$"));
        String csvReview = asMaker(post("/api/data-versions/" + second + "/send/review").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subscriberIds\":[" + bothFormats + "]}"));
        Number csvJobId = JsonPath.read(asMaker(post("/api/data-versions/" + second + "/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subscriberIds\":[" + bothFormats + "],\"reviewToken\":\"" + JsonPath.read(csvReview, "$.reviewToken") + "\"}")), "$.id");
        String csvJob = awaitFinished(csvJobId);
        assertEquals("COMPLETED", JsonPath.read(csvJob, "$.status"), csvJob);
        assertEquals(2, ((Number) JsonPath.read(csvJob, "$.totalSubscribers")).intValue(), "one file per format");
        List<String> archives = JsonPath.read(csvJob, "$.subscribers[*].archiveFileName");
        assertTrue(archives.get(0).endsWith(".xml") && archives.get(1).endsWith(".zip"), archives.toString());
        Number zipId = JsonPath.read(csvJob, "$.subscribers[1].id");
        assertEquals(csv, unzip(mockMvc.perform(get("/api/jobs/" + csvJobId + "/files/" + zipId).with(user("maker").roles("MAKER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()), "the delivered ZIP is the version's CSV");
        assertEquals("MATCH", JsonPath.read(asMaker(post("/api/jobs/" + csvJobId + "/files/" + zipId + "/proof")), "$.result"));

        // ---- A record that goes, then comes back: older versions keep what they held.
        jdbc.execute("DELETE FROM tg_person WHERE person_id = 3");
        String v3 = asMaker(post("/api/data-versions?familyId=" + family));
        assertEquals(3, ((Number) JsonPath.read(v3, "$.version.number")).intValue());
        assertEquals(6, records(family, null), "a removed record only gets its end");
        assertFalse(download(get("/api/data-versions/" + JsonPath.read(v3, "$.version.id") + "/xml")).contains("person_id=\"3\""));
        assertEquals(expected, download(get("/api/data-versions/" + second + "/xml")), "version 2 is unchanged");
        jdbc.execute("INSERT INTO tg_person VALUES (3, 1990)");
        String v4 = asMaker(post("/api/data-versions?familyId=" + family));
        assertEquals(4, ((Number) JsonPath.read(v4, "$.version.number")).intValue());
        assertEquals(7, records(family, null), "the record is back: one new row");
        assertTrue(download(get("/api/data-versions/" + JsonPath.read(v4, "$.version.id") + "/xml")).contains("person_id=\"3\""));
        assertEquals(false, JsonPath.read(asMaker(post("/api/data-versions?familyId=" + family)), "$.created"));
        String back = asMaker(get("/api/data-versions/" + JsonPath.read(v4, "$.version.id") + "/compare/" + second + "/summary"));
        assertEquals(List.of(0, 0, 0, 3), List.of("added", "removed", "changed", "unchanged").stream()
                .map(count -> ((Number) JsonPath.read(back, "$.groups[0]." + count)).intValue()).toList(), "version 4 holds what version 2 held");
    }

    /** The record rows stored for a list, all or those matching a condition. */
    private int records(Number family, String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ver_export_data_record WHERE family_id = ?"
                + (condition == null ? "" : " AND " + condition), Integer.class, family);
    }

    private String awaitFinished(Number jobId) throws Exception {
        String job = null;
        for (int attempt = 0; attempt < 100; attempt++) {
            job = asMaker(get("/api/jobs/" + jobId));
            if (List.of("COMPLETED", "FAILED").contains(JsonPath.read(job, "$.status"))) {
                return job;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Send " + jobId + " did not finish: " + job);
    }

    private String asMaker(MockHttpServletRequestBuilder request) throws Exception {
        return body(mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn());
    }

    /** A streamed file download (FileResponses.temporary answers asynchronously). */
    private String download(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult started = mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn();
        return body(mockMvc.perform(MockMvcRequestBuilders.asyncDispatch(started)).andExpect(status().isOk()).andReturn());
    }

    private byte[] downloadBytes(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult started = mockMvc.perform(request.with(user("maker").roles("MAKER"))).andExpect(status().isOk()).andReturn();
        return mockMvc.perform(MockMvcRequestBuilders.asyncDispatch(started)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private static Map<String, String> unzip(byte[] zip) throws Exception {
        Map<String, String> files = new java.util.TreeMap<>();
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            for (java.util.zip.ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
