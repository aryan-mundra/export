package com.bnpp.export.repository;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Locale;

/**
 * Reads a value of a source table as a plain Java value, the same whatever Oracle type holds it, so record keys,
 * stored JSON and XML do not depend on how a column was declared:
 * <ul>
 *   <li>NUMBER: a whole number becomes a Long (1, not 1.0 or 1E+3); a decimal keeps its digits without trailing
 *       zeros (1.5, not 1.50).</li>
 *   <li>DATE: a LocalDate when it holds no time of day, else a LocalDateTime. TIMESTAMP: a LocalDateTime.
 *       TIMESTAMP WITH TIME ZONE: an OffsetDateTime.</li>
 *   <li>CLOB: its text.</li>
 * </ul>
 */
final class SourceValues {

    private static final BigDecimal LONG_MIN = BigDecimal.valueOf(Long.MIN_VALUE);
    private static final BigDecimal LONG_MAX = BigDecimal.valueOf(Long.MAX_VALUE);

    private SourceValues() {
    }

    static Object read(ResultSet rs, int column, ResultSetMetaData meta) throws SQLException {
        int type = meta.getColumnType(column);
        String typeName = String.valueOf(meta.getColumnTypeName(column)).toUpperCase(Locale.ROOT);
        Object value = switch (type) {
            case Types.NUMERIC, Types.DECIMAL, Types.INTEGER, Types.BIGINT, Types.SMALLINT, Types.TINYINT -> number(rs.getBigDecimal(column));
            case Types.DATE, Types.TIMESTAMP -> dateTime(rs.getTimestamp(column), typeName.equals("DATE"));
            case Types.TIMESTAMP_WITH_TIMEZONE, -101 -> rs.getObject(column, OffsetDateTime.class);
            case -102 -> dateTime(rs.getTimestamp(column), false); // TIMESTAMP WITH LOCAL TIME ZONE
            case Types.CLOB, Types.NCLOB, Types.LONGVARCHAR, Types.LONGNVARCHAR -> rs.getString(column);
            default -> rs.getObject(column);
        };
        return rs.wasNull() ? null : value;
    }

    /** A number as a Long when it is whole and fits, else without trailing zeros. */
    static Object number(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal plain = value.stripTrailingZeros();
        if (plain.scale() <= 0) {
            if (plain.compareTo(LONG_MIN) >= 0 && plain.compareTo(LONG_MAX) <= 0) {
                return plain.longValueExact();
            }
            return new BigInteger(plain.toPlainString());
        }
        return plain;
    }

    private static Object dateTime(Timestamp value, boolean oracleDate) {
        if (value == null) {
            return null;
        }
        LocalDateTime time = value.toLocalDateTime();
        return oracleDate && time.toLocalTime().equals(LocalTime.MIDNIGHT) ? time.toLocalDate() : time;
    }
}
