package com.newlandnpt.sdk.hiusb.processor;

import java.util.ArrayList;
import java.util.List;

final class MethodDescriptor {

    final String methodId;
    final String methodName;
    final TypeModel requestType;
    final TypeModel responseType;

    MethodDescriptor(String methodId, String methodName, TypeModel requestType, TypeModel responseType) {
        this.methodId = methodId;
        this.methodName = methodName;
        this.requestType = requestType;
        this.responseType = responseType;
    }

    static List<MethodDescriptor> sortedCopy(List<MethodDescriptor> methods) {
        List<MethodDescriptor> copy = new ArrayList<>(methods);
        copy.sort((left, right) -> left.methodId.compareTo(right.methodId));
        return copy;
    }
}
