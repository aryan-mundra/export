package com.bnpp.export.service;

import com.bnpp.export.dto.DataVersionPageResponse;
import com.bnpp.export.dto.DataVersionResponse;
import com.bnpp.export.dto.FileDownload;
import com.bnpp.export.dto.TakeVersionResponse;
import com.bnpp.export.model.DataVersion;
import com.bnpp.export.model.VersionLayout;

import java.io.Writer;
import java.util.List;

/**
 * Data versions of lists: the list's data at a moment, stored so it can be sent, compared and sent again exactly.
 * A new version is stored only when the data changed.
 */
public interface DataVersionService {

    /** Reads the list's current data: a new version when it changed, otherwise the newest one. */
    TakeVersionResponse take(Long familyId);

    /** A page of the versions of a list, newest first; {@code limit} is at most 100. */
    DataVersionPageResponse versions(Long familyId, int offset, int limit);

    DataVersion get(Long id);

    /** What a version was built from: its groups, tables, columns and XML names. */
    VersionLayout layout(Long id);

    /** A stored version as group XML. */
    FileDownload xml(Long id);

    /** Writes a stored version as group XML; returns the number of records. */
    long writeXml(Long id, Writer out);

    /** A stored version as a ZIP of CSV files: one per group and one per related table. */
    FileDownload csv(Long id);

    /** Writes a stored version as a ZIP of CSV files into {@code target}; returns the number of records. */
    long writeCsv(Long id, java.nio.file.Path target);
}
