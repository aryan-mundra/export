package com.bnpp.export.service.impl;

import com.bnpp.export.dto.DataVersionPageResponse;
import com.bnpp.export.dto.DataVersionResponse;
import com.bnpp.export.dto.FileDownload;
import com.bnpp.export.dto.TakeVersionResponse;
import com.bnpp.export.entity.FormatField;
import com.bnpp.export.entity.FormatTemplate;
import com.bnpp.export.exception.BadRequestException;
import com.bnpp.export.exception.ResourceNotFoundException;
import com.bnpp.export.model.DataVersion;
import com.bnpp.export.model.GroupSelection;
import com.bnpp.export.model.TableGroup;
import com.bnpp.export.model.VersionLayout;
import com.bnpp.export.repository.DataVersionRepository;
import com.bnpp.export.repository.GroupRecordRepository;
import com.bnpp.export.security.CurrentUser;
import com.bnpp.export.service.AuditService;
import com.bnpp.export.service.DataVersionService;
import com.bnpp.export.service.FormatTemplateService;
import com.bnpp.export.service.TableGroupService;
import com.bnpp.export.util.Hashing;
import com.bnpp.export.util.OffsetPage;
import com.bnpp.export.util.XmlNames;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link DataVersionService}.
 *
 * <p>Taking a version reads every record of every group the list uses and turns each into a canonical document
 * ({@link RecordDocuments}). The version's fingerprint is the hash of its layout and of every (group, key, hash); when
 * it equals the list's newest version, that version is returned and nothing is stored. Records are staged in a file
 * while read, so memory use does not grow with the list, and nothing is written until the data is known to be new.
 * A new version then writes only the records that are new or changed since the newest one
 * ({@link DataVersionRepository#storeStaged}).
 */
@Service
public class DataVersionServiceImpl implements DataVersionService {

    private static final int PAGE = GroupRecordRepository.BATCH;

    private final TableGroupService tableGroups;
    private final GroupRecordRepository groupRecords;
    private final DataVersionRepository versions;
    private final FormatTemplateService templates;
    private final TransactionTemplate transactions;
    private final AuditService audit;

    public DataVersionServiceImpl(TableGroupService tableGroups, GroupRecordRepository groupRecords, DataVersionRepository versions,
                                  FormatTemplateService templates, TransactionTemplate transactions, AuditService audit) {
        this.tableGroups = tableGroups;
        this.groupRecords = groupRecords;
        this.versions = versions;
        this.templates = templates;
        this.transactions = transactions;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ taking a version

    @Override
    public TakeVersionResponse take(Long familyId) {
        FormatTemplate template = templates.inUse(familyId).or(() -> templates.latest(familyId))
                .orElseThrow(() -> new ResourceNotFoundException("List not found"));
        List<GroupSelection> selections = tableGroups.selections(templates.fields(template.getId()));
        if (selections.isEmpty()) {
            throw new BadRequestException(template.getName() + " has no columns from the table groups");
        }
        String layout = RecordDocuments.write(GroupXml.layout(selections));
        MessageDigest fingerprint = Hashing.sha256();
        fingerprint.update(layout.getBytes(StandardCharsets.UTF_8));
        Map<String, Long> counts = new LinkedHashMap<>();
        Path staging = null;
        try {
            staging = Files.createTempFile("regliss-data-version", ".tsv");
            try (BufferedWriter out = Files.newBufferedWriter(staging, StandardCharsets.UTF_8)) {
                for (GroupSelection selection : selections) {
                    stage(selection, fingerprint, counts, out);
                }
            }
            String print = Hashing.hex(fingerprint.digest());
            DataVersion latest = versions.findLatest(familyId).orElse(null);
            if (latest != null && print.equals(versions.fingerprint(latest.id()))) {
                return new TakeVersionResponse(DataVersionResponse.from(latest), false);
            }
            Path file = staging;
            Stored result = transactions.execute(status -> {
                // One take of a list at a time: another take may have stored the same data while this one was reading.
                versions.lockList(familyId);
                DataVersion newest = versions.findLatest(familyId).orElse(null);
                if (newest != null && print.equals(versions.fingerprint(newest.id()))) {
                    return new Stored(newest.id(), false);
                }
                return new Stored(store(template, layout, print, counts, file), true);
            });
            DataVersion stored = get(result.id());
            if (!result.created()) {
                return new TakeVersionResponse(DataVersionResponse.from(stored), false);
            }
            audit.template(template.getId(), "DATA_VERSION_CREATED",
                    "\"" + template.getName() + "\" data version " + stored.number() + " stored: " + counts);
            return new TakeVersionResponse(DataVersionResponse.from(stored), true);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not stage the data version: " + ex.getMessage(), ex);
        } finally {
            deleteQuietly(staging);
        }
    }

    /** The version a take ends with, and whether it stored it. */
    private record Stored(Long id, boolean created) {
    }

    /** Writes a group's records to the staging file as "group TAB key TAB hash TAB document" lines. */
    private void stage(GroupSelection selection, MessageDigest fingerprint, Map<String, Long> counts, BufferedWriter out) {
        String group = selection.group().name();
        String key = selection.resolved().keyColumn();
        counts.put(group, 0L);
        groupRecords.stream(selection, row -> {
            String recordKey = String.valueOf(row.get(key)).trim();
            String doc = RecordDocuments.write(RecordDocuments.build(selection, selection.group().root().table(), row));
            String hash = Hashing.sha256(doc);
            fingerprint.update((group + '\u0000' + recordKey + '\u0000' + hash + '\n').getBytes(StandardCharsets.UTF_8));
            counts.merge(group, 1L, Long::sum);
            try {
                out.write(group + '\t' + recordKey + '\t' + hash + '\t' + doc + '\n');
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
    }

    /**
     * Stores the staged file as the list's new newest version: its header; then the key and hash of every record go to
     * the staging table, the records that went or changed are ended, and only the new and changed records are written,
     * their documents read from the file. The list is locked.
     */
    private Long store(FormatTemplate template, String layout, String fingerprint, Map<String, Long> counts, Path staging) {
        Long familyId = template.getFamilyId();
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        int number = versions.nextNumber(familyId);
        Long id = versions.insert(familyId, template.getId(), template.getVersionNumber(), template.getName(),
                number, fingerprint, total, counts, layout, CurrentUser.displayName());
        List<Object[]> batch = new ArrayList<>(PAGE);
        try (BufferedReader in = Files.newBufferedReader(staging, StandardCharsets.UTF_8)) {
            long lineNo = 0;
            String line;
            while ((line = in.readLine()) != null) {
                String[] parts = line.split("\t", 4);
                batch.add(new Object[] {parts[0], parts[1], parts[2], lineNo++});
                if (batch.size() == PAGE) {
                    versions.stage(batch);
                    batch.clear();
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        if (!batch.isEmpty()) {
            versions.stage(batch);
        }
        versions.stagedTwice().ifPresent(twice -> {
            throw new BadRequestException("Group " + twice[0] + " has key " + twice[1] + " twice: the root key must be unique");
        });
        versions.endChanged(familyId, number);
        writeNewRecords(familyId, number, staging);
        return id;
    }

    /** Writes the new and changed records of version {@code number}, reading the file once, in line order. */
    private void writeNewRecords(Long familyId, int number, Path staging) {
        List<Object[]> batch = new ArrayList<>(PAGE);
        try (BufferedReader in = Files.newBufferedReader(staging, StandardCharsets.UTF_8)) {
            long[] next = {0};
            versions.newLines(familyId, wanted -> {
                try {
                    String line;
                    do {
                        line = in.readLine();
                        if (line == null) {
                            throw new IllegalStateException("Staging file ended before line " + wanted);
                        }
                    } while (next[0]++ < wanted);
                    String[] parts = line.split("\t", 4);
                    batch.add(new Object[] {parts[0], parts[1], parts[2], parts[3]});
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
                if (batch.size() == PAGE) {
                    versions.insertRecords(familyId, number, batch);
                    batch.clear();
                }
            });
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        if (!batch.isEmpty()) {
            versions.insertRecords(familyId, number, batch);
        }
    }

    // ------------------------------------------------------------------ reading

    @Override
    public DataVersionPageResponse versions(Long familyId, int offset, int limit) {
        OffsetPage page = OffsetPage.of(offset, limit);
        return new DataVersionPageResponse(versions.countByFamily(familyId), (int) page.offset(),
                versions.findByFamily(familyId, (int) page.offset(), page.limit()).stream().map(DataVersionResponse::from).toList());
    }

    @Override
    public DataVersion get(Long id) {
        return versions.find(id).orElseThrow(() -> new ResourceNotFoundException("Data version not found"));
    }

    @Override
    public VersionLayout layout(Long id) {
        return RecordDocuments.read(versions.layout(id), VersionLayout.class);
    }

    // ------------------------------------------------------------------ XML

    @Override
    public FileDownload xml(Long id) {
        DataVersion version = get(id);
        try {
            Path file = Files.createTempFile("regliss-data-version", ".xml");
            try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                writeXml(id, out);
            } catch (IOException | RuntimeException ex) {
                Files.deleteIfExists(file);
                throw ex;
            }
            return FileDownload.temporary(XmlNames.element(version.listName()) + "_data_v" + version.number() + ".xml", file);
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the XML file", ex);
        }
    }

    @Override
    public long writeXml(Long id, Writer out) {
        DataVersion version = get(id);
        VersionLayout layout = layout(id);
        try {
            GroupXml.open(out, version.listName(), version.templateVersion(), version.number(), version.createdAt().withNano(0).toString(), version.records());
            long total = 0;
            for (VersionLayout.Group group : layout.groups()) {
                GroupXml.openGroup(out, group, version.groups().getOrDefault(group.name(), 0L));
                String last = null;
                List<String[]> page;
                do {
                    page = versions.page(id, group.name(), last, PAGE);
                    for (String[] record : page) {
                        out.append(GroupXml.record(group, record[0], RecordDocuments.read(record[1])));
                        total++;
                        last = record[0];
                    }
                } while (page.size() == PAGE);
                GroupXml.closeGroup(out, group);
            }
            GroupXml.close(out);
            return total;
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the XML file: " + ex.getMessage(), ex);
        }
    }

    // ------------------------------------------------------------------ CSV

    @Override
    public FileDownload csv(Long id) {
        DataVersion version = get(id);
        try {
            Path file = Files.createTempFile("regliss-data-version", ".zip");
            try {
                writeCsv(id, file);
            } catch (RuntimeException ex) {
                Files.deleteIfExists(file);
                throw ex;
            }
            return FileDownload.temporary(XmlNames.element(version.listName()) + "_data_v" + version.number() + "_csv.zip", file);
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the CSV file", ex);
        }
    }

    @Override
    public long writeCsv(Long id, Path target) {
        VersionLayout layout = layout(id);
        try (GroupCsv csv = new GroupCsv(Files.createTempDirectory("regliss-csv"), layout)) {
            long total = 0;
            for (VersionLayout.Group group : layout.groups()) {
                String last = null;
                List<String[]> page;
                do {
                    page = versions.page(id, group.name(), last, PAGE);
                    for (String[] record : page) {
                        csv.add(group, record[0], RecordDocuments.read(record[1]));
                        total++;
                        last = record[0];
                    }
                } while (page.size() == PAGE);
            }
            csv.zipTo(target);
            return total;
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the CSV file: " + ex.getMessage(), ex);
        }
    }

    private static void deleteQuietly(Path file) {
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // a temporary file: the system clears it
            }
        }
    }
}
