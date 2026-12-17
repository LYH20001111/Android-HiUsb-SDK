package com.newlandnpt.sdk.hiusb.serialization;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.JsonReader;
import com.squareup.moshi.JsonWriter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 枚举解码容错：对端新增枚举常量属于允许的版本差异，不能因为本地不认识这个值就让整次调用失败。
 * <p>
 * 只容忍「未知枚举名」；JSON 类型不符（把对象、布尔当枚举）仍然照常抛异常，避免把真实的数据错误吞掉。
 */
public final class TolerantEnumAdapter {

    /** 未知枚举名解码为 {@code null}，由业务按「字段未设置」处理 */
    public static <T extends Enum<T>> JsonAdapter<T> create(Class<T> enumType) {
        return new EnumAdapter<>(enumType);
    }

    /** 列表内未知枚举值直接跳过，避免在集合里插入 null 让调用方踩空指针 */
    public static <T extends Enum<T>> JsonAdapter<List<T>> createList(Class<T> enumType) {
        return new EnumListAdapter<>(new EnumAdapter<T>(enumType));
    }

    private static final class EnumAdapter<T extends Enum<T>> extends JsonAdapter<T> {

        private final T[] constants;

        EnumAdapter(Class<T> enumType) {
            this.constants = enumType.getEnumConstants();
        }

        @Override
        public T fromJson(JsonReader reader) throws IOException {
            // 先按字符串读取：类型不符时由 JsonReader 自己抛异常，不做兜底
            String name = reader.nextString();
            for (T constant : constants) {
                if (constant.name().equals(name)) {
                    return constant;
                }
            }
            return null;
        }

        @Override
        public void toJson(JsonWriter writer, T value) throws IOException {
            writer.value(value.name());
        }
    }

    private static final class EnumListAdapter<T extends Enum<T>> extends JsonAdapter<List<T>> {

        private final JsonAdapter<T> elementAdapter;

        EnumListAdapter(JsonAdapter<T> elementAdapter) {
            this.elementAdapter = elementAdapter;
        }

        @Override
        public List<T> fromJson(JsonReader reader) throws IOException {
            List<T> values = new ArrayList<>();
            reader.beginArray();
            while (reader.hasNext()) {
                if (reader.peek() == JsonReader.Token.NULL) {
                    reader.nextNull();
                    continue;
                }
                T value = elementAdapter.fromJson(reader);
                if (value != null) {
                    values.add(value);
                }
            }
            reader.endArray();
            return values;
        }

        @Override
        public void toJson(JsonWriter writer, List<T> value) throws IOException {
            writer.beginArray();
            for (T element : value) {
                elementAdapter.toJson(writer, element);
            }
            writer.endArray();
        }
    }

    private TolerantEnumAdapter() {
    }
}
