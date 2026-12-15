package com.newlandnpt.sdk.hiusb.serialization;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.Moshi;

import java.util.Map;

public final class MoshiPayloadCodec implements PayloadCodec {

    private final Moshi moshi;

    public MoshiPayloadCodec(HiUsbAdapterProvider... providers) {
        Moshi.Builder builder = new Moshi.Builder();
        if (providers != null) {
            for (HiUsbAdapterProvider provider : providers) {
                if (provider != null) {
                    provider.registerAdapters(builder);
                }
            }
        }
        this.moshi = builder.build();
    }

    public Moshi moshi() {
        return moshi;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> toPayload(Object model) {
        if (model == null) {
            return null;
        }
        JsonAdapter<Object> adapter = (JsonAdapter<Object>) moshi.adapter(model.getClass());
        Object tree;
        try {
            tree = adapter.toJsonValue(model);
        } catch (RuntimeException e) {
            throw new HiUsbSerializationException("failed to serialize " + model.getClass().getName(), e);
        }
        if (tree == null) {
            return null;
        }
        if (!(tree instanceof Map)) {
            throw new HiUsbSerializationException("payload of " + model.getClass().getName()
                    + " is not a JSON object");
        }
        return (Map<String, Object>) tree;
    }

    @Override
    public <T> T fromPayload(Map<String, Object> payload, Class<T> type) {
        if (payload == null) {
            return null;
        }
        JsonAdapter<T> adapter = moshi.adapter(type);
        try {
            return adapter.fromJsonValue(payload);
        } catch (RuntimeException e) {
            throw new HiUsbSerializationException("failed to deserialize " + type.getName(), e);
        }
    }
}
