package com.newlandnpt.sdk.hiusb.rpc;

import com.squareup.moshi.JsonReader;
import com.squareup.moshi.JsonWriter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonTrees {

    private JsonTrees() {
    }

    public static Object read(JsonReader reader) throws IOException {
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                return readObject(reader);
            case BEGIN_ARRAY:
                return readArray(reader);
            case STRING:
                return reader.nextString();
            case NUMBER:
                return readNumber(reader.nextString());
            case BOOLEAN:
                return reader.nextBoolean();
            case NULL:
                reader.nextNull();
                return null;
            default:
                throw new RpcProtocolException("unexpected token " + reader.peek());
        }
    }

    public static Map<String, Object> readObject(JsonReader reader) throws IOException {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            throw new RpcProtocolException("expected object but was " + reader.peek());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            result.put(name, read(reader));
        }
        reader.endObject();
        return result;
    }

    public static List<Object> readArray(JsonReader reader) throws IOException {
        if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
            throw new RpcProtocolException("expected array but was " + reader.peek());
        }
        List<Object> result = new ArrayList<>();
        reader.beginArray();
        while (reader.hasNext()) {
            result.add(read(reader));
        }
        reader.endArray();
        return result;
    }

    private static Object readNumber(String raw) {
        if (raw.indexOf('.') < 0 && raw.indexOf('e') < 0 && raw.indexOf('E') < 0) {
            try {
                return Long.valueOf(raw);
            } catch (NumberFormatException ignored) {
                return Double.valueOf(raw);
            }
        }
        return Double.valueOf(raw);
    }

    public static void write(JsonWriter writer, Object value) throws IOException {
        if (value == null) {
            writer.nullValue();
        } else if (value instanceof Map) {
            writer.beginObject();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                writer.name(String.valueOf(entry.getKey()));
                write(writer, entry.getValue());
            }
            writer.endObject();
        } else if (value instanceof List) {
            writer.beginArray();
            for (Object item : (List<?>) value) {
                write(writer, item);
            }
            writer.endArray();
        } else if (value instanceof String) {
            writer.value((String) value);
        } else if (value instanceof Boolean) {
            writer.value(((Boolean) value).booleanValue());
        } else if (value instanceof Integer || value instanceof Long || value instanceof Short
                || value instanceof Byte) {
            writer.value(((Number) value).longValue());
        } else if (value instanceof Number) {
            writer.value(((Number) value).doubleValue());
        } else {
            writer.value(String.valueOf(value));
        }
    }

    public static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    public static int asInt(Object value, int defaultValue) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt((String) value);
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asList(Object value) {
        return value instanceof List ? (List<Object>) value : null;
    }
}
