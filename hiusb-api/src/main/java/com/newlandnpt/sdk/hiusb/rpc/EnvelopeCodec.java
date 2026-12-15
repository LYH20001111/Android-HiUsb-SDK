package com.newlandnpt.sdk.hiusb.rpc;

import com.squareup.moshi.JsonReader;
import com.squareup.moshi.JsonWriter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Map;

import okio.Buffer;

public final class EnvelopeCodec {

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    public byte[] encode(Envelope envelope) {
        return encodeToString(envelope).getBytes(UTF_8);
    }

    public String encodeToString(Envelope envelope) {
        Buffer buffer = new Buffer();
        JsonWriter writer = JsonWriter.of(buffer);
        try {
            writer.setIndent("  ");
            writer.beginObject();
            writer.name(Protocol.FIELD_TYPE);
            writer.value(envelope.type().name());
            writer.name(Protocol.FIELD_PROTOCOL_VERSION);
            writer.value((long) envelope.protocolVersion());
            if (envelope.sessionId() != null) {
                writer.name(Protocol.FIELD_SESSION_ID);
                writer.value(envelope.sessionId());
            }
            if (envelope.requestId() != null) {
                writer.name(Protocol.FIELD_REQUEST_ID);
                writer.value(envelope.requestId());
            }
            if (envelope.appId() != null) {
                writer.name(Protocol.FIELD_APP_ID);
                writer.value(envelope.appId());
            }
            if (envelope.serviceId() != null) {
                writer.name(Protocol.FIELD_SERVICE_ID);
                writer.value(envelope.serviceId());
            }
            if (envelope.methodId() != null) {
                writer.name(Protocol.FIELD_METHOD_ID);
                writer.value(envelope.methodId());
            }
            if (envelope.status() != null) {
                writer.name(Protocol.FIELD_STATUS);
                writer.value(envelope.status().name());
                writer.name(Protocol.FIELD_ERROR_CODE);
                writer.value((long) envelope.errorCode());
                writer.name(Protocol.FIELD_ERROR_MESSAGE);
                if (envelope.errorMessage() == null) {
                    writer.nullValue();
                } else {
                    writer.value(envelope.errorMessage());
                }
            }
            writer.name(Protocol.FIELD_PAYLOAD);
            JsonTrees.write(writer, envelope.payload());
            writer.endObject();
        } catch (IOException e) {
            throw new RpcProtocolException("failed to encode envelope", e);
        } finally {
            try {
                writer.close();
            } catch (IOException ignored) {
            }
        }
        return buffer.readUtf8();
    }

    public Envelope decode(byte[] data) {
        return decode(new String(data, UTF_8));
    }

    public Envelope decode(String json) {
        Buffer buffer = new Buffer().writeUtf8(json);
        JsonReader reader = JsonReader.of(buffer);
        try {
            Map<String, Object> fields = JsonTrees.readObject(reader);
            MessageType type = MessageType.fromWireName(JsonTrees.asString(fields.get(Protocol.FIELD_TYPE)));
            if (type == null) {
                throw new RpcProtocolException("missing or unknown message type");
            }
            Envelope envelope = new Envelope()
                    .type(type)
                    .protocolVersion(JsonTrees.asInt(fields.get(Protocol.FIELD_PROTOCOL_VERSION), 0))
                    .sessionId(JsonTrees.asString(fields.get(Protocol.FIELD_SESSION_ID)))
                    .requestId(JsonTrees.asString(fields.get(Protocol.FIELD_REQUEST_ID)))
                    .appId(JsonTrees.asString(fields.get(Protocol.FIELD_APP_ID)))
                    .serviceId(JsonTrees.asString(fields.get(Protocol.FIELD_SERVICE_ID)))
                    .methodId(JsonTrees.asString(fields.get(Protocol.FIELD_METHOD_ID)))
                    .payload(JsonTrees.asMap(fields.get(Protocol.FIELD_PAYLOAD)));
            String status = JsonTrees.asString(fields.get(Protocol.FIELD_STATUS));
            if (status != null) {
                RpcStatus rpcStatus = RpcStatus.fromWireName(status);
                if (rpcStatus == null) {
                    rpcStatus = RpcStatus.INTERNAL_ERROR;
                }
                envelope.status(rpcStatus)
                        .errorCode(JsonTrees.asInt(fields.get(Protocol.FIELD_ERROR_CODE), rpcStatus.defaultErrorCode()))
                        .errorMessage(JsonTrees.asString(fields.get(Protocol.FIELD_ERROR_MESSAGE)));
            }
            return envelope;
        } catch (IOException e) {
            throw new RpcProtocolException("failed to decode envelope", e);
        } finally {
            try {
                reader.close();
            } catch (IOException ignored) {
            }
        }
    }
}
