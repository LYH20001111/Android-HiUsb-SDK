package com.newlandnpt.sdk.hiusb.processor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.TypeMirror;

final class Annotations {

    private Annotations() {
    }

    static String stringValue(Element element, String annotationType, String key, String defaultValue) {
        Object value = valueOf(element, annotationType, key);
        if (value instanceof String) {
            return (String) value;
        }
        if (value instanceof javax.lang.model.element.VariableElement) {
            return ((javax.lang.model.element.VariableElement) value).getSimpleName().toString();
        }
        return defaultValue;
    }

    static boolean booleanValue(Element element, String annotationType, String key, boolean defaultValue) {
        Object value = valueOf(element, annotationType, key);
        return value instanceof Boolean ? (Boolean) value : defaultValue;
    }

    static boolean has(Element element, String annotationType) {
        for (AnnotationMirror mirror : element.getAnnotationMirrors()) {
            if (mirror.getAnnotationType().toString().equals(annotationType)) {
                return true;
            }
        }
        return false;
    }

    static List<TypeMirror> typeList(Element element, String annotationType, String key) {
        List<TypeMirror> types = new ArrayList<>();
        for (AnnotationMirror mirror : element.getAnnotationMirrors()) {
            if (!mirror.getAnnotationType().toString().equals(annotationType)) {
                continue;
            }
            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> entry
                    : mirror.getElementValues().entrySet()) {
                if (!entry.getKey().getSimpleName().contentEquals(key)) {
                    continue;
                }
                Object value = entry.getValue().getValue();
                if (!(value instanceof List)) {
                    continue;
                }
                for (Object item : (List<?>) value) {
                    if (item instanceof AnnotationValue) {
                        Object itemValue = ((AnnotationValue) item).getValue();
                        if (itemValue instanceof TypeMirror) {
                            types.add((TypeMirror) itemValue);
                        }
                    }
                }
            }
        }
        return types;
    }

    private static Object valueOf(Element element, String annotationType, String key) {
        for (AnnotationMirror mirror : element.getAnnotationMirrors()) {
            if (!mirror.getAnnotationType().toString().equals(annotationType)) {
                continue;
            }
            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> entry
                    : mirror.getElementValues().entrySet()) {
                if (entry.getKey().getSimpleName().contentEquals(key)) {
                    return entry.getValue().getValue();
                }
            }
        }
        return null;
    }
}
