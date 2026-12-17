package com.newlandnpt.sdk.hiusb.processor;

import com.squareup.javapoet.AnnotationSpec;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.Modifier;

final class AdapterGenerator {

    private static final ClassName JSON_ADAPTER = ClassName.get("com.squareup.moshi", "JsonAdapter");
    private static final ClassName JSON_ADAPTER_FACTORY =
            ClassName.get("com.squareup.moshi", "JsonAdapter", "Factory");
    private static final ClassName JSON_READER = ClassName.get("com.squareup.moshi", "JsonReader");
    private static final ClassName JSON_WRITER = ClassName.get("com.squareup.moshi", "JsonWriter");
    private static final ClassName MOSHI = ClassName.get("com.squareup.moshi", "Moshi");
    private static final ClassName TOLERANT_ENUM_ADAPTER =
            ClassName.get("com.newlandnpt.sdk.hiusb.serialization", "TolerantEnumAdapter");
    private static final ClassName MOSHI_TYPES = ClassName.get("com.squareup.moshi", "Types");
    private static final ClassName LIST = ClassName.get(List.class);
    private static final ClassName IO_EXCEPTION = ClassName.get(IOException.class);

    private AdapterGenerator() {
    }

    static String adapterClassName(TypeModel model) {
        return model.element.getSimpleName().toString() + "_HiUsbJsonAdapter";
    }

    static JavaFile generate(String packageName, TypeModel model) {
        ClassName modelClass = ClassName.get(model.element);
        String adapterName = adapterClassName(model);
        ClassName adapterClass = ClassName.get(packageName, adapterName);
        TypeName boxedModel = modelClass.box();

        TypeSpec factory = TypeSpec.anonymousClassBuilder("")
                .addSuperinterface(JSON_ADAPTER_FACTORY)
                .addMethod(MethodSpec.methodBuilder("create")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(ParameterizedTypeName.get(JSON_ADAPTER, com.squareup.javapoet.WildcardTypeName.subtypeOf(Object.class)))
                        .addParameter(ClassName.get(Type.class), "type")
                        .addParameter(ParameterizedTypeName.get(ClassName.get(Set.class),
                                com.squareup.javapoet.WildcardTypeName.subtypeOf(ClassName.get(Annotation.class))), "annotations")
                        .addParameter(MOSHI, "moshi")
                        .addStatement("if (type != $T.class) return null", modelClass)
                        .addStatement("return new $T(moshi).nullSafe()", adapterClass)
                        .build())
                .build();

        TypeSpec.Builder builder = TypeSpec.classBuilder(adapterName)
                .addModifiers(Modifier.PUBLIC, Modifier.FINAL)
                .addAnnotation(AnnotationSpec.builder(SuppressWarnings.class)
                        .addMember("value", "$S", "unchecked")
                        .build())
                .superclass(ParameterizedTypeName.get(JSON_ADAPTER, boxedModel))
                .addField(FieldSpec.builder(JSON_ADAPTER_FACTORY, "FACTORY",
                                Modifier.PUBLIC, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$L", factory)
                        .build());

        List<TypeModel.FieldModel> fields = model.fields;
        for (int i = 0; i < fields.size(); i++) {
            TypeModel.FieldModel field = fields.get(i);
            builder.addField(FieldSpec.builder(adapterType(field.type), adapterField(i),
                            Modifier.PRIVATE, Modifier.FINAL)
                    .build());
        }

        MethodSpec.Builder constructor = MethodSpec.constructorBuilder()
                .addModifiers(Modifier.PUBLIC)
                .addParameter(MOSHI, "moshi");
        for (int i = 0; i < fields.size(); i++) {
            TypeModel.FieldModel field = fields.get(i);
            if (field.type.kind == TypeModel.Kind.LIST) {
                constructor.addStatement("this.$L = ($T) (JsonAdapter<?>) $L.nullSafe()",
                        adapterField(i), adapterType(field.type), adapterExpression(field.type));
            } else {
                constructor.addStatement("this.$L = $L.nullSafe()", adapterField(i),
                        adapterExpression(field.type));
            }
        }
        builder.addMethod(constructor.build());

        MethodSpec.Builder fromJson = MethodSpec.methodBuilder("fromJson")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(boxedModel)
                .addParameter(JSON_READER, "reader")
                .addException(IO_EXCEPTION)
                .addStatement("$T result = new $T()", modelClass, modelClass)
                .addStatement("reader.beginObject()")
                .beginControlFlow("while (reader.hasNext())")
                .addStatement("$T name = reader.nextName()", String.class);

        for (int i = 0; i < fields.size(); i++) {
            TypeModel.FieldModel field = fields.get(i);
            String keyword = i == 0 ? "if" : "else if";
            String condition = keyword + " (name.equals($S))";
            fromJson.beginControlFlow(condition, field.jsonName);
            if (field.nullable) {
                fromJson.addStatement("result.$L = $L.fromJson(reader)", field.name, adapterField(i));
            } else {
                TypeName boxed = boxedTypeName(field.type);
                fromJson.addStatement("$T value = $L.fromJson(reader)", boxed, adapterField(i));
                fromJson.addStatement("result.$L = value == null ? $L : value.$L()", field.name,
                        defaultValue(field.type), unboxMethod(field.type));
            }
            fromJson.endControlFlow();
        }
        if (!fields.isEmpty()) {
            fromJson.beginControlFlow("else");
            fromJson.addStatement("reader.skipValue()");
            fromJson.endControlFlow();
        }
        fromJson.endControlFlow();
        fromJson.addStatement("reader.endObject()")
                .addStatement("return result");
        builder.addMethod(fromJson.build());

        MethodSpec.Builder toJson = MethodSpec.methodBuilder("toJson")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(TypeName.VOID)
                .addParameter(JSON_WRITER, "writer")
                .addParameter(boxedModel, "value")
                .addException(IO_EXCEPTION)
                .addStatement("writer.beginObject()");
        for (int i = 0; i < fields.size(); i++) {
            TypeModel.FieldModel field = fields.get(i);
            toJson.addStatement("writer.name($S)", field.jsonName);
            toJson.addStatement("$L.toJson(writer, value.$L)", adapterField(i), field.name);
        }
        toJson.addStatement("writer.endObject()");
        builder.addMethod(toJson.build());

        return JavaFile.builder(packageName, builder.build())
                .addFileComment("Generated by HiUsb SDK. Do not modify.")
                .skipJavaLangImports(true)
                .build();
    }

    private static String adapterField(int index) {
        return "adapter" + index;
    }

    private static ParameterizedTypeName adapterType(TypeModel type) {
        return ParameterizedTypeName.get(JSON_ADAPTER, boxedTypeName(type));
    }

    static TypeName boxedTypeName(TypeModel type) {
        switch (type.kind) {
            case STRING:
                return ClassName.get(String.class);
            case BOOLEAN:
                return ClassName.get(Boolean.class);
            case INT:
                return ClassName.get(Integer.class);
            case LONG:
                return ClassName.get(Long.class);
            case SHORT:
                return ClassName.get(Short.class);
            case BYTE:
                return ClassName.get(Byte.class);
            case FLOAT:
                return ClassName.get(Float.class);
            case DOUBLE:
                return ClassName.get(Double.class);
            case ENUM:
            case MODEL:
                return ClassName.get(type.element);
            case LIST:
                return ParameterizedTypeName.get(LIST, boxedTypeName(type.item));
            default:
                return ClassName.get(Object.class);
        }
    }

    private static CodeBlock adapterExpression(TypeModel type) {
        if (type.kind == TypeModel.Kind.LIST) {
            if (type.item.kind == TypeModel.Kind.ENUM) {
                // 列表内的枚举同样要容忍未知常量，否则整次调用会失败
                return CodeBlock.of("$T.createList($T.class)",
                        TOLERANT_ENUM_ADAPTER, ClassName.get(type.item.element));
            }
            return CodeBlock.of("moshi.adapter($T.newParameterizedType($T.class, $T.class))",
                    MOSHI_TYPES, LIST, boxedTypeName(type.item));
        }
        if (type.kind == TypeModel.Kind.ENUM) {
            // 未知枚举值不能抛异常：对端新增枚举常量属于允许的版本差异，这里降级为 null
            return CodeBlock.of("$T.create($T.class)",
                    TOLERANT_ENUM_ADAPTER, ClassName.get(type.element));
        }
        return CodeBlock.of("moshi.adapter($T.class)", boxedTypeName(type));
    }

    private static String unboxMethod(TypeModel type) {
        switch (type.kind) {
            case BOOLEAN:
                return "booleanValue";
            case INT:
                return "intValue";
            case LONG:
                return "longValue";
            case SHORT:
                return "shortValue";
            case BYTE:
                return "byteValue";
            case FLOAT:
                return "floatValue";
            case DOUBLE:
                return "doubleValue";
            default:
                return "intValue";
        }
    }

    private static String defaultValue(TypeModel type) {
        switch (type.kind) {
            case BOOLEAN:
                return "false";
            case INT:
                return "0";
            case LONG:
                return "0L";
            case SHORT:
                return "(short) 0";
            case BYTE:
                return "(byte) 0";
            case FLOAT:
                return "0f";
            case DOUBLE:
                return "0d";
            default:
                return "null";
        }
    }
}
