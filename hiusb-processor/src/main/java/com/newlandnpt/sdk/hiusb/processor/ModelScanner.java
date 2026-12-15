package com.newlandnpt.sdk.hiusb.processor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

final class ModelScanner {

    private static final String JSON_ANNOTATION = "com.squareup.moshi.Json";

    private static final Map<String, TypeModel.Kind> BOXED_TYPES = new LinkedHashMap<>();

    static {
        BOXED_TYPES.put("java.lang.String", TypeModel.Kind.STRING);
        BOXED_TYPES.put("java.lang.Boolean", TypeModel.Kind.BOOLEAN);
        BOXED_TYPES.put("java.lang.Integer", TypeModel.Kind.INT);
        BOXED_TYPES.put("java.lang.Long", TypeModel.Kind.LONG);
        BOXED_TYPES.put("java.lang.Short", TypeModel.Kind.SHORT);
        BOXED_TYPES.put("java.lang.Byte", TypeModel.Kind.BYTE);
        BOXED_TYPES.put("java.lang.Float", TypeModel.Kind.FLOAT);
        BOXED_TYPES.put("java.lang.Double", TypeModel.Kind.DOUBLE);
    }

    private final Types types;
    private final Elements elements;
    private final Messager messager;
    private final Map<String, TypeModel> models = new LinkedHashMap<>();
    private final Set<String> inProgress = new HashSet<>();
    private boolean failed;

    ModelScanner(ProcessingEnvironment environment) {
        this.types = environment.getTypeUtils();
        this.elements = environment.getElementUtils();
        this.messager = environment.getMessager();
    }

    Collection<TypeModel> models() {
        return models.values();
    }

    boolean failed() {
        return failed;
    }

    TypeModel scan(TypeMirror type, Element site) {
        if (type == null) {
            error(site, "type is null");
            return TypeModel.of(TypeModel.Kind.UNSUPPORTED, null);
        }
        switch (type.getKind()) {
            case BOOLEAN:
                return TypeModel.of(TypeModel.Kind.BOOLEAN, type);
            case INT:
                return TypeModel.of(TypeModel.Kind.INT, type);
            case LONG:
                return TypeModel.of(TypeModel.Kind.LONG, type);
            case SHORT:
                return TypeModel.of(TypeModel.Kind.SHORT, type);
            case BYTE:
                return TypeModel.of(TypeModel.Kind.BYTE, type);
            case FLOAT:
                return TypeModel.of(TypeModel.Kind.FLOAT, type);
            case DOUBLE:
                return TypeModel.of(TypeModel.Kind.DOUBLE, type);
            case DECLARED:
                return scanDeclared((DeclaredType) type, site);
            default:
                error(site, "unsupported type " + type);
                return TypeModel.of(TypeModel.Kind.UNSUPPORTED, type);
        }
    }

    private TypeModel scanDeclared(DeclaredType type, Element site) {
        TypeElement element = (TypeElement) type.asElement();
        String qualifiedName = element.getQualifiedName().toString();
        TypeModel.Kind boxed = BOXED_TYPES.get(qualifiedName);
        if (boxed != null) {
            return TypeModel.of(boxed, type);
        }
        if (qualifiedName.equals("java.util.List")) {
            List<? extends TypeMirror> arguments = type.getTypeArguments();
            if (arguments.size() != 1) {
                error(site, "List must declare exactly one type argument");
                return TypeModel.of(TypeModel.Kind.UNSUPPORTED, type);
            }
            TypeModel item = scan(arguments.get(0), site);
            if (item.kind == TypeModel.Kind.LIST) {
                error(site, "nested List is not supported");
                return TypeModel.of(TypeModel.Kind.UNSUPPORTED, type);
            }
            return TypeModel.ofList(type, item);
        }
        if (element.getKind() == ElementKind.ENUM) {
            List<String> constants = new ArrayList<>();
            for (Element enclosed : element.getEnclosedElements()) {
                if (enclosed.getKind() == ElementKind.ENUM_CONSTANT) {
                    constants.add(enclosed.getSimpleName().toString());
                }
            }
            return TypeModel.ofEnum(type, element, constants);
        }
        if (element.getKind() == ElementKind.CLASS) {
            return scanModel((DeclaredType) type, element, site);
        }
        error(site, "unsupported type " + type);
        return TypeModel.of(TypeModel.Kind.UNSUPPORTED, type);
    }

    private TypeModel scanModel(DeclaredType type, TypeElement element, Element site) {
        String qualifiedName = element.getQualifiedName().toString();
        TypeModel existing = models.get(qualifiedName);
        if (existing != null) {
            return existing;
        }
        if (!inProgress.add(qualifiedName)) {
            error(site, "cyclic model reference detected at " + qualifiedName);
            return TypeModel.of(TypeModel.Kind.UNSUPPORTED, type);
        }
        List<TypeModel.FieldModel> fields = new ArrayList<>();
        for (Element enclosed : element.getEnclosedElements()) {
            if (enclosed.getKind() != ElementKind.FIELD) {
                continue;
            }
            VariableElement field = (VariableElement) enclosed;
            if (!TypeModel.FieldModel.isInstanceField(field)) {
                continue;
            }
            if (!field.getModifiers().contains(javax.lang.model.element.Modifier.PUBLIC)) {
                error(field, "field " + field.getSimpleName() + " must be public");
                continue;
            }
            if (field.getModifiers().contains(javax.lang.model.element.Modifier.FINAL)) {
                error(field, "field " + field.getSimpleName() + " must not be final");
                continue;
            }
            TypeModel fieldType = scan(field.asType(), field);
            if (fieldType.kind == TypeModel.Kind.UNSUPPORTED) {
                continue;
            }
            fields.add(new TypeModel.FieldModel(
                    field.getSimpleName().toString(),
                    jsonNameOf(field),
                    fieldType,
                    !fieldType.isPrimitive(),
                    field));
        }
        inProgress.remove(qualifiedName);
        if (fields.isEmpty()) {
            error(element, "model " + qualifiedName + " has no serializable public field");
        }
        TypeModel model = TypeModel.ofModel(type, element, fields);
        models.put(qualifiedName, model);
        return model;
    }

    private String jsonNameOf(VariableElement field) {
        for (javax.lang.model.element.AnnotationMirror mirror : field.getAnnotationMirrors()) {
            String annotationType = mirror.getAnnotationType().toString();
            if (!JSON_ANNOTATION.equals(annotationType)) {
                continue;
            }
            for (Map.Entry<? extends javax.lang.model.element.ExecutableElement, ? extends javax.lang.model.element.AnnotationValue> entry
                    : mirror.getElementValues().entrySet()) {
                if (!entry.getKey().getSimpleName().contentEquals("name")) {
                    continue;
                }
                Object value = entry.getValue().getValue();
                if (value instanceof String && !((String) value).isEmpty()) {
                    return (String) value;
                }
            }
        }
        return field.getSimpleName().toString();
    }

    private void error(Element element, String message) {
        failed = true;
        messager.printMessage(Diagnostic.Kind.ERROR, message, element);
    }
}
