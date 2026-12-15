package com.newlandnpt.sdk.hiusb.processor;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

final class Fingerprints {

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private Fingerprints() {
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                builder.append(Character.forDigit((b >> 4) & 0xF, 16));
                builder.append(Character.forDigit(b & 0xF, 16));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    static String describe(TypeModel type) {
        switch (type.kind) {
            case STRING:
                return "\"string\"";
            case BOOLEAN:
                return "\"boolean\"";
            case INT:
                return "\"int\"";
            case LONG:
                return "\"long\"";
            case SHORT:
                return "\"short\"";
            case BYTE:
                return "\"byte\"";
            case FLOAT:
                return "\"float\"";
            case DOUBLE:
                return "\"double\"";
            case ENUM:
                return "{\"enum\":\"" + type.qualifiedName() + "\",\"values\":" + stringArray(type.enumConstants) + "}";
            case LIST:
                return "{\"list\":" + describe(type.item) + "}";
            case MODEL:
                return "{\"model\":\"" + type.qualifiedName() + "\",\"fields\":" + describeFields(type.fields) + "}";
            default:
                return "\"unsupported\"";
        }
    }

    private static String describeFields(List<TypeModel.FieldModel> fields) {
        StringBuilder builder = new StringBuilder("[");
        List<TypeModel.FieldModel> sorted = TypeModel.FieldModel.sortedCopy(fields);
        for (int i = 0; i < sorted.size(); i++) {
            TypeModel.FieldModel field = sorted.get(i);
            if (i > 0) {
                builder.append(',');
            }
            builder.append("{\"name\":\"").append(field.name)
                    .append("\",\"json\":\"").append(field.jsonName)
                    .append("\",\"nullable\":").append(field.nullable)
                    .append(",\"type\":").append(describe(field.type))
                    .append('}');
        }
        return builder.append(']').toString();
    }

    static String describeService(String appId, String serviceId, List<MethodDescriptor> methods) {
        StringBuilder builder = new StringBuilder();
        builder.append("{\"app\":\"").append(appId)
                .append("\",\"service\":\"").append(serviceId)
                .append("\",\"methods\":[");
        List<MethodDescriptor> sorted = MethodDescriptor.sortedCopy(methods);
        for (int i = 0; i < sorted.size(); i++) {
            MethodDescriptor method = sorted.get(i);
            if (i > 0) {
                builder.append(',');
            }
            builder.append("{\"id\":\"").append(method.methodId)
                    .append("\",\"request\":").append(describe(method.requestType))
                    .append(",\"response\":").append(describe(method.responseType))
                    .append('}');
        }
        return builder.append("]}").toString();
    }

    static String describeApp(String appId, List<ServiceDescriptor> services) {
        StringBuilder builder = new StringBuilder();
        builder.append("{\"app\":\"").append(appId).append("\",\"services\":[");
        List<ServiceDescriptor> sorted = ServiceDescriptor.sortedCopy(services);
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            ServiceDescriptor service = sorted.get(i);
            builder.append("{\"service\":\"").append(service.serviceId)
                    .append("\",\"fingerprint\":\"").append(service.fingerprint)
                    .append("\"}");
        }
        return builder.append("]}").toString();
    }

    private static String stringArray(List<String> values) {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append('"').append(values.get(i)).append('"');
        }
        return builder.append(']').toString();
    }
}
