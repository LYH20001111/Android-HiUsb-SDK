package com.newlandnpt.sdk.hiusb.processor;

import com.squareup.javapoet.AnnotationSpec;

final class AnnotationSpecHolder {

    private AnnotationSpecHolder() {
    }

    static AnnotationSpec suppressUnchecked() {
        return AnnotationSpec.builder(SuppressWarnings.class)
                .addMember("value", "$S", "unchecked")
                .build();
    }
}
