package com.bnpp.export.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Small helpers for building SQL safely: LIKE escaping and quoted names. */
public final class SqlUtils {

    /** A name Oracle stores in upper case when it is written without quotes (how tables are normally created). */
    private static final Pattern UNQUOTED_UPPER = Pattern.compile("[A-Z][A-Z0-9_$#]*");
    private static final Pattern LOWER = Pattern.compile("[a-z][a-z0-9_$#]*");

    private SqlUtils() {
    }

    /** Oracle's limit on the values of one IN list. */
    public static final int IN_LIMIT = 1000;

    /** Runs a query taking an IN list once per 1,000 values and joins the results (none for no values). */
    public static <T> List<T> inChunks(Collection<Long> values, Function<List<Long>, List<T>> query) {
        List<Long> all = List.copyOf(new LinkedHashSet<>(values));
        List<T> found = new ArrayList<>();
        for (int from = 0; from < all.size(); from += IN_LIMIT) {
            found.addAll(query.apply(all.subList(from, Math.min(all.size(), from + IN_LIMIT))));
        }
        return found;
    }

    /** Escapes LIKE wildcards; use with {@code ESCAPE '\'}. */
    public static String likeEscape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * How the module names a table, column or schema read from Oracle's catalog: a name created without quotes
     * (GS_PERSON) is shown and stored in lower case (gs_person), so lists, previews and XML element names look the same
     * whatever case the catalog uses. Any other name (created with quotes, mixed case) is kept as it is.
     */
    public static String displayName(String catalogName) {
        return catalogName != null && UNQUOTED_UPPER.matcher(catalogName).matches() ? catalogName.toLowerCase(Locale.ROOT) : catalogName;
    }

    /**
     * A quoted identifier for Oracle, safe for any name read from the catalog. A lower-case name is the display form of
     * an upper-case catalog name (see {@link #displayName}), so it is quoted in upper case.
     */
    public static String quote(String identifier) {
        String name = LOWER.matcher(identifier).matches() ? identifier.toUpperCase(Locale.ROOT) : identifier;
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }
}
