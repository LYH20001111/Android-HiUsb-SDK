package com.newlandnpt.sdk.hiusb.processor;

import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import java.util.ArrayList;
import java.util.List;

final class TypeModel {

    enum Kind {
        STRING,
        BOOLEAN,
        INT,
        LONG,
        SHORT,
        BYTE,
        FLOAT,
        DOUBLE,
        ENUM,
        MODEL,
        LIST,
        UNSUPPORTED
    }

    final Kind kind;
    final TypeMirror mirror;
    final TypeElement element;
    final TypeModel item;
    final List<FieldModel> fields;
    final List<String> enumConstants;

    private TypeModel(Kind kind,
                      TypeMirror mirror,
                      TypeElement element,
                      TypeModel item,
                      List<FieldModel> fields,
                      List<String> enumConstants) {
        this.kind = kind;
        this.mirror = mirror;
        this.element = element;
        this.item = item;
        this.fields = fields;
        this.enumConstants = enumConstants;
    }

    static TypeModel of(Kind kind, TypeMirror mirror) {
        return new TypeModel(kind, mirror, null, null, null, null);
    }

    static TypeModel ofEnum(TypeMirror mirror, TypeElement element, List<String> constants) {
        return new TypeModel(Kind.ENUM, mirror, element, null, null, constants);
    }

    static TypeModel ofModel(TypeMirror mirror, TypeElement element, List<FieldModel> fields) {
        return new TypeModel(Kind.MODEL, mirror, element, null, fields, null);
    }

    static TypeModel ofList(TypeMirror mirror, TypeModel item) {
        return new TypeModel(Kind.LIST, mirror, null, item, null, null);
    }

    boolean isPrimitive() {
        switch (kind) {
            case BOOLEAN:
            case INT:
            case LONG:
            case SHORT:
            case BYTE:
            case FLOAT:
            case DOUBLE:
                return true;
            default:
                return false;
        }
    }

    String qualifiedName() {
        return element == null ? String.valueOf(mirror) : element.getQualifiedName().toString();
    }

    static final class FieldModel {

        final String name;
        final String jsonName;
        final TypeModel type;
        final boolean nullable;
        final Element origin;

        FieldModel(String name, String jsonName, TypeModel type, boolean nullable, Element origin) {
            this.name = name;
            this.jsonName = jsonName;
            this.type = type;
            this.nullable = nullable;
            this.origin = origin;
        }

        static List<FieldModel> sortedCopy(List<FieldModel> fields) {
            List<FieldModel> copy = new ArrayList<>(fields);
            copy.sort((left, right) -> left.jsonName.compareTo(right.jsonName));
            return copy;
        }

        static boolean isInstanceField(VariableElement field) {
            if (field.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)) {
                return false;
            }
            if (field.getModifiers().contains(javax.lang.model.element.Modifier.TRANSIENT)) {
                return false;
            }
            return true;
        }
    }
}
