package jcsveditor.io;

import org.apache.parquet.example.data.Group;
import org.apache.parquet.io.api.Binary;
import org.apache.parquet.schema.GroupType;
import org.apache.parquet.schema.LogicalTypeAnnotation;
import org.apache.parquet.schema.PrimitiveType;
import org.apache.parquet.schema.Type;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Formats Parquet {@link Group} fields (primitives, logical types, legacy INT96 timestamps,
 * and nested structs/lists/maps) into clean human-readable strings for tabular display.
 */
final class ParquetValueFormatter {
    private static final int JULIAN_EPOCH_OFFSET_DAYS = 2_440_588;
    private static final long NANOS_PER_DAY = 86_400L * 1_000_000_000L;
    private static final HexFormat HEX = HexFormat.of();

    private ParquetValueFormatter() {
    }

    static String formatField(Group group, int fieldIndex, Type fieldType) {
        int repetitionCount = group.getFieldRepetitionCount(fieldIndex);
        if (repetitionCount == 0) {
            return "";
        }
        if (fieldType.isRepetition(Type.Repetition.REPEATED)) {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < repetitionCount; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(formatSingleValue(group, fieldIndex, i, fieldType));
            }
            sb.append(']');
            return sb.toString();
        }
        return formatSingleValue(group, fieldIndex, 0, fieldType);
    }

    private static String formatSingleValue(Group group, int fieldIndex, int repetitionIndex, Type fieldType) {
        if (fieldType.isPrimitive()) {
            return formatPrimitive(group, fieldIndex, repetitionIndex, fieldType.asPrimitiveType());
        }
        return formatGroup(group.getGroup(fieldIndex, repetitionIndex), fieldType.asGroupType());
    }

    private static String formatGroup(Group nested, GroupType groupType) {
        LogicalTypeAnnotation logicalType = groupType.getLogicalTypeAnnotation();
        if (logicalType instanceof LogicalTypeAnnotation.ListLogicalTypeAnnotation) {
            return formatListGroup(nested, groupType);
        }
        if (logicalType instanceof LogicalTypeAnnotation.MapLogicalTypeAnnotation) {
            return formatMapGroup(nested, groupType);
        }

        StringBuilder sb = new StringBuilder("{");
        int fieldCount = groupType.getFieldCount();
        for (int i = 0; i < fieldCount; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Type childType = groupType.getType(i);
            sb.append(childType.getName()).append(": ");
            int count = nested.getFieldRepetitionCount(i);
            sb.append(count == 0 ? "null" : formatField(nested, i, childType));
        }
        sb.append('}');
        return sb.toString();
    }

    private static String formatListGroup(Group listGroup, GroupType listType) {
        if (listType.getFieldCount() != 1) {
            return listGroup.toString();
        }
        Type repeatedType = listType.getType(0);
        int count = listGroup.getFieldRepetitionCount(0);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            if (!repeatedType.isPrimitive() && repeatedType.asGroupType().getFieldCount() == 1) {
                Group elementWrapper = listGroup.getGroup(0, i);
                Type elementType = repeatedType.asGroupType().getType(0);
                sb.append(elementWrapper.getFieldRepetitionCount(0) == 0
                        ? "null"
                        : formatField(elementWrapper, 0, elementType));
            } else {
                sb.append(formatSingleValue(listGroup, 0, i, repeatedType));
            }
        }
        sb.append(']');
        return sb.toString();
    }

    private static String formatMapGroup(Group mapGroup, GroupType mapType) {
        if (mapType.getFieldCount() != 1) {
            return mapGroup.toString();
        }
        Type keyValueType = mapType.getType(0);
        if (keyValueType.isPrimitive() || keyValueType.asGroupType().getFieldCount() < 2) {
            return mapGroup.toString();
        }
        GroupType kvGroupType = keyValueType.asGroupType();
        int count = mapGroup.getFieldRepetitionCount(0);
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Group entry = mapGroup.getGroup(0, i);
            String key = entry.getFieldRepetitionCount(0) == 0
                    ? "null"
                    : formatField(entry, 0, kvGroupType.getType(0));
            String value = entry.getFieldRepetitionCount(1) == 0
                    ? "null"
                    : formatField(entry, 1, kvGroupType.getType(1));
            sb.append(key).append('=').append(value);
        }
        sb.append('}');
        return sb.toString();
    }

    private static String formatPrimitive(Group group, int fieldIndex, int repetitionIndex, PrimitiveType primitiveType) {
        LogicalTypeAnnotation logicalType = primitiveType.getLogicalTypeAnnotation();
        return switch (primitiveType.getPrimitiveTypeName()) {
            case BOOLEAN -> Boolean.toString(group.getBoolean(fieldIndex, repetitionIndex));
            case INT32 -> formatInt32(group.getInteger(fieldIndex, repetitionIndex), logicalType);
            case INT64 -> formatInt64(group.getLong(fieldIndex, repetitionIndex), logicalType);
            case FLOAT -> Float.toString(group.getFloat(fieldIndex, repetitionIndex));
            case DOUBLE -> Double.toString(group.getDouble(fieldIndex, repetitionIndex));
            case INT96 -> formatInt96Timestamp(group.getInt96(fieldIndex, repetitionIndex));
            case BINARY, FIXED_LEN_BYTE_ARRAY -> formatBinary(group.getBinary(fieldIndex, repetitionIndex), logicalType);
        };
    }

    private static String formatInt32(int value, LogicalTypeAnnotation logicalType) {
        if (logicalType instanceof LogicalTypeAnnotation.DateLogicalTypeAnnotation) {
            return LocalDate.ofEpochDay(value).toString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.TimeLogicalTypeAnnotation timeType
                && timeType.getUnit() == LogicalTypeAnnotation.TimeUnit.MILLIS) {
            return LocalTime.ofNanoOfDay((long) value * 1_000_000L).toString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.DecimalLogicalTypeAnnotation decimalType) {
            return BigDecimal.valueOf(value, decimalType.getScale()).toPlainString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.IntLogicalTypeAnnotation intType && !intType.isSigned()) {
            return Integer.toUnsignedString(value);
        }
        return Integer.toString(value);
    }

    private static String formatInt64(long value, LogicalTypeAnnotation logicalType) {
        if (logicalType instanceof LogicalTypeAnnotation.TimestampLogicalTypeAnnotation tsType) {
            return formatTimestamp(value, tsType.getUnit(), tsType.isAdjustedToUTC());
        }
        if (logicalType instanceof LogicalTypeAnnotation.TimeLogicalTypeAnnotation timeType) {
            long nanos = switch (timeType.getUnit()) {
                case MILLIS -> value * 1_000_000L;
                case MICROS -> value * 1_000L;
                case NANOS -> value;
            };
            return LocalTime.ofNanoOfDay(nanos).toString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.DecimalLogicalTypeAnnotation decimalType) {
            return BigDecimal.valueOf(value, decimalType.getScale()).toPlainString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.IntLogicalTypeAnnotation intType && !intType.isSigned()) {
            return Long.toUnsignedString(value);
        }
        return Long.toString(value);
    }

    private static String formatTimestamp(long value, LogicalTypeAnnotation.TimeUnit unit, boolean adjustedToUtc) {
        Instant instant = switch (unit) {
            case MILLIS -> Instant.ofEpochMilli(value);
            case MICROS -> Instant.ofEpochSecond(Math.floorDiv(value, 1_000_000L), Math.floorMod(value, 1_000_000L) * 1_000L);
            case NANOS -> Instant.ofEpochSecond(Math.floorDiv(value, 1_000_000_000L), Math.floorMod(value, 1_000_000_000L));
        };
        return adjustedToUtc
                ? instant.toString()
                : LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toString();
    }

    private static String formatInt96Timestamp(Binary binary) {
        byte[] bytes = binary.getBytes();
        if (bytes.length != 12) {
            return "0x" + HEX.formatHex(bytes);
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        long nanosOfDay = buf.getLong();
        int julianDay = buf.getInt();
        long epochDays = (long) julianDay - JULIAN_EPOCH_OFFSET_DAYS;
        long epochSeconds = epochDays * 86_400L + Math.floorDiv(nanosOfDay, 1_000_000_000L);
        long nanoAdjustment = Math.floorMod(nanosOfDay, 1_000_000_000L);
        if (nanosOfDay < 0 || nanosOfDay >= NANOS_PER_DAY) {
            return "0x" + HEX.formatHex(bytes);
        }
        return Instant.ofEpochSecond(epochSeconds, nanoAdjustment).toString();
    }

    private static String formatBinary(Binary binary, LogicalTypeAnnotation logicalType) {
        if (logicalType instanceof LogicalTypeAnnotation.StringLogicalTypeAnnotation
                || logicalType instanceof LogicalTypeAnnotation.EnumLogicalTypeAnnotation
                || logicalType instanceof LogicalTypeAnnotation.JsonLogicalTypeAnnotation) {
            return binary.toStringUsingUTF8();
        }
        if (logicalType instanceof LogicalTypeAnnotation.DecimalLogicalTypeAnnotation decimalType) {
            BigInteger unscaled = new BigInteger(binary.getBytes());
            return new BigDecimal(unscaled, decimalType.getScale()).toPlainString();
        }
        if (logicalType instanceof LogicalTypeAnnotation.UUIDLogicalTypeAnnotation && binary.length() == 16) {
            ByteBuffer bb = ByteBuffer.wrap(binary.getBytes());
            return new UUID(bb.getLong(), bb.getLong()).toString();
        }
        return "0x" + HEX.formatHex(binary.getBytes());
    }
}
