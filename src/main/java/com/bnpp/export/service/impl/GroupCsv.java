package com.bnpp.export.service.impl;

import com.bnpp.export.model.VersionLayout;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The one place that decides what the CSV looks like (see docs/csv-format.md). The export is a ZIP with one CSV per
 * group (its records) and one per related table, each related row carrying the group's key so it can be joined back.
 * Records are added one at a time into temporary files, then packed, so a large list is never held in memory.
 *
 * <pre>
 * Person.csv                  person_id,birth_year,...
 * Person_person_address.csv   person_id,address_no,city,...      (address_no: the row's own id, when the table has one)
 * </pre>
 *
 * Comma separated, UTF-8 without a byte order mark, a header row in every file (also an empty one), values quoted
 * when they hold a comma, quote or line break (RFC 4180), lines ending with CRLF.
 */
final class GroupCsv implements AutoCloseable {

    private final Path dir;
    private final Map<String, Sheet> sheets = new LinkedHashMap<>();
    private final Map<String, VersionLayout.Group> groups = new LinkedHashMap<>();

    /** A CSV file being written: its columns and its writer. */
    private record Sheet(String fileName, List<String> columns, Writer out) {
    }

    GroupCsv(Path workDir, VersionLayout layout) {
        this.dir = workDir;
        try {
            Files.createDirectories(workDir);
            Set<String> names = new HashSet<>();
            for (VersionLayout.Group group : layout.groups()) {
                groups.put(group.name(), group);
                for (VersionLayout.Table table : group.tables()) {
                    sheets.put(sheetKey(group, table.table()), open(group, table, names));
                }
            }
        } catch (IOException ex) {
            close();
            throw new UncheckedIOException("Unable to write the CSV file: " + ex.getMessage(), ex);
        }
    }

    private Sheet open(VersionLayout.Group group, VersionLayout.Table table, Set<String> names) throws IOException {
        boolean root = table.parent() == null;
        String base = root ? group.name() : group.name() + "_" + table.element();
        String fileName = fileName(base, names);
        List<String> columns = columns(group, table);
        Path path = dir.resolve(fileName);
        Writer out = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8));
        Sheet sheet = new Sheet(fileName, columns, out);
        line(out, columns);
        return sheet;
    }

    /** Key, the ids of the rows above (deeper tables), the row's own id, then the list's columns for the table. */
    private static List<String> columns(VersionLayout.Group group, VersionLayout.Table table) {
        List<String> columns = new ArrayList<>();
        Set<String> used = new HashSet<>();
        add(columns, used, group.keyAttribute());
        if (table.parent() != null) {
            List<VersionLayout.Table> above = new ArrayList<>();
            for (VersionLayout.Table up = group.table(table.parent()); up != null && up.parent() != null; up = group.table(up.parent())) {
                above.add(0, up);
            }
            for (VersionLayout.Table up : above) {
                if (up.hasId()) {
                    add(columns, used, up.element() + "_" + idName(up));
                }
            }
            if (table.hasId()) {
                add(columns, used, idName(table));
            }
        }
        for (String header : table.headers()) {
            add(columns, used, header);
        }
        return columns;
    }

    private static String idName(VersionLayout.Table table) {
        return table.idColumn() == null ? "id" : table.idColumn();
    }

    /** Adds a column; a name already used gets the ending _row (then a number) so every column name is unique. */
    private static void add(List<String> columns, Set<String> used, String name) {
        String candidate = name;
        int n = 1;
        while (!used.add(candidate.toLowerCase(Locale.ROOT))) {
            candidate = name + "_row" + (n++ == 1 ? "" : String.valueOf(n - 1));
        }
        columns.add(candidate);
    }

    private static String fileName(String base, Set<String> names) {
        String clean = base.replaceAll("[^A-Za-z0-9_-]", "_");
        String name = clean;
        int n = 2;
        while (!names.add(name.toLowerCase(Locale.ROOT))) {
            name = clean + "_" + n++;
        }
        return name + ".csv";
    }

    private static String sheetKey(VersionLayout.Group group, String table) {
        return group.name() + "\u0000" + table.toLowerCase(Locale.ROOT);
    }

    /** Adds one record of {@code group}: its own line, and a line for each related row at any depth. */
    void add(VersionLayout.Group group, String key, Map<String, Object> doc) {
        try {
            row(group, group.rootTable(), doc, key, new ArrayList<>());
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the CSV file: " + ex.getMessage(), ex);
        }
    }

    private void row(VersionLayout.Group group, String table, Map<String, Object> node, String key, List<String> aboveIds) throws IOException {
        VersionLayout.Table layout = group.table(table);
        Sheet sheet = sheets.get(sheetKey(group, table));
        List<String> cells = new ArrayList<>();
        cells.add(key);
        boolean root = layout.parent() == null;
        if (!root) {
            cells.addAll(aboveIds);
            if (layout.hasId()) {
                cells.add(text(node.get(RecordDocuments.ID)));
            }
        }
        Map<String, Object> values = RecordDocuments.values(node);
        for (String header : layout.headers()) {
            cells.add(text(values.get(header)));
        }
        line(sheet.out(), cells);
        List<String> below = new ArrayList<>(aboveIds);
        if (!root && layout.hasId()) {
            below.add(text(node.get(RecordDocuments.ID)));
        }
        for (VersionLayout.Table child : group.childrenOf(table)) {
            for (Map<String, Object> childRow : RecordDocuments.rows(node, child.table())) {
                row(group, child.table(), childRow, key, below);
            }
        }
    }

    /** Packs the files into {@code target} (one entry per file) and removes the working files. */
    void zipTo(Path target) {
        try {
            for (Sheet sheet : sheets.values()) {
                sheet.out().close();
            }
            try (OutputStream file = Files.newOutputStream(target); ZipOutputStream zip = new ZipOutputStream(file, StandardCharsets.UTF_8)) {
                for (Sheet sheet : sheets.values()) {
                    zip.putNextEntry(new ZipEntry(sheet.fileName()));
                    Files.copy(dir.resolve(sheet.fileName()), zip);
                    zip.closeEntry();
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to write the CSV file: " + ex.getMessage(), ex);
        } finally {
            close();
        }
    }

    /** Closes and deletes the working files. */
    @Override
    public void close() {
        for (Sheet sheet : sheets.values()) {
            try {
                sheet.out().close();
            } catch (IOException ignored) {
                // being cleaned up
            }
        }
        try (var files = Files.exists(dir) ? Files.list(dir) : java.util.stream.Stream.<Path>empty()) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
            Files.deleteIfExists(dir);
        } catch (IOException ignored) {
            // a temporary folder: the system clears it
        }
    }

    private static void line(Writer out, List<String> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            out.write(quote(cells.get(i)));
        }
        out.write("\r\n");
    }

    static String quote(String value) {
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0 && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
