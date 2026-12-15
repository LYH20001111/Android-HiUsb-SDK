package com.newlandnpt.sdk.hiusb.serialization;

import java.util.Map;

public interface PayloadCodec {

    Map<String, Object> toPayload(Object model);

    <T> T fromPayload(Map<String, Object> payload, Class<T> type);
}
