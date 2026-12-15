package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.squareup.moshi.FromJson;
import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.Moshi;
import com.squareup.moshi.ToJson;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MoshiPayloadCodecTest {

    public enum Currency {
        CNY,
        USD
    }

    public static final class Item {
        public String name;
        public int quantity;
    }

    public static final class PayRequest extends HiUsbRequest {
        public String orderId;
        public long amount;
        public boolean vip;
        public Currency currency;
        public List<String> tags;
        public List<Item> items;
    }

    public static final class CustomType {
        public String raw;

        public CustomType() {
        }

        public CustomType(String raw) {
            this.raw = raw;
        }
    }

    public static final class CustomHolder extends HiUsbRequest {
        public CustomType value;
    }

    public static final class CustomTypeAdapter {
        @ToJson
        String toJson(CustomType type) {
            return type == null ? null : "custom:" + type.raw;
        }

        @FromJson
        CustomType fromJson(String raw) {
            return raw == null ? null : new CustomType(raw.substring("custom:".length()));
        }
    }

    @Test
    public void serializesAndDeserializesModel() {
        MoshiPayloadCodec codec = new MoshiPayloadCodec();
        PayRequest request = new PayRequest();
        request.orderId = "ORDER-9";
        request.amount = 42L;
        request.vip = true;
        request.currency = Currency.USD;
        request.tags = Arrays.asList("a", "b");
        Item item = new Item();
        item.name = "card";
        item.quantity = 2;
        request.items = Arrays.asList(item);

        Map<String, Object> payload = codec.toPayload(request);

        assertEquals("ORDER-9", payload.get("orderId"));
        assertEquals(42L, payload.get("amount"));
        assertEquals(Boolean.TRUE, payload.get("vip"));
        assertEquals("USD", payload.get("currency"));
        assertEquals(Arrays.asList("a", "b"), payload.get("tags"));
        assertEquals(1, ((List<?>) payload.get("items")).size());

        PayRequest restored = codec.fromPayload(payload, PayRequest.class);
        assertEquals("ORDER-9", restored.orderId);
        assertEquals(42L, restored.amount);
        assertTrue(restored.vip);
        assertEquals(Currency.USD, restored.currency);
        assertEquals(Arrays.asList("a", "b"), restored.tags);
        assertEquals("card", restored.items.get(0).name);
        assertEquals(2, restored.items.get(0).quantity);
    }

    @Test
    public void handlesExplicitNullFields() {
        MoshiPayloadCodec codec = new MoshiPayloadCodec();
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("orderId", null);
        payload.put("amount", 7L);

        PayRequest restored = codec.fromPayload(payload, PayRequest.class);
        assertNull(restored.orderId);
        assertEquals(7L, restored.amount);
    }

    @Test
    public void toleratesMissingFields() {
        MoshiPayloadCodec codec = new MoshiPayloadCodec();
        PayRequest restored = codec.fromPayload(new java.util.LinkedHashMap<String, Object>(), PayRequest.class);
        assertNull(restored.orderId);
        assertEquals(0L, restored.amount);
        assertFalse(restored.vip);
        assertNull(restored.currency);
    }

    @Test
    public void acceptsUnknownFields() {
        MoshiPayloadCodec codec = new MoshiPayloadCodec();
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("orderId", "O-1");
        payload.put("unknown", "ignored");
        payload.put("anotherUnknown", 5L);

        PayRequest restored = codec.fromPayload(payload, PayRequest.class);
        assertEquals("O-1", restored.orderId);
    }

    @Test
    public void supportsCustomAdapter() {
        Moshi moshi = new Moshi.Builder().add(new CustomTypeAdapter()).build();
        JsonAdapter<CustomHolder> adapter = moshi.adapter(CustomHolder.class);

        CustomHolder holder = new CustomHolder();
        holder.value = new CustomType("abc");
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) adapter.toJsonValue(holder);

        assertEquals("custom:abc", payload.get("value"));

        CustomHolder restored = adapter.fromJsonValue(payload);
        assertEquals("abc", restored.value.raw);
    }
}
