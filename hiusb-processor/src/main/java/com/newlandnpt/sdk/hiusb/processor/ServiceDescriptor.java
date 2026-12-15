package com.newlandnpt.sdk.hiusb.processor;

import java.util.ArrayList;
import java.util.List;

import javax.lang.model.element.TypeElement;

final class ServiceDescriptor {

    final TypeElement serviceType;
    final TypeElement implementationType;
    final String serviceId;
    final List<MethodDescriptor> methods;
    String fingerprint;

    ServiceDescriptor(TypeElement serviceType,
                      TypeElement implementationType,
                      String serviceId,
                      List<MethodDescriptor> methods) {
        this.serviceType = serviceType;
        this.implementationType = implementationType;
        this.serviceId = serviceId;
        this.methods = methods;
    }

    static List<ServiceDescriptor> sortedCopy(List<ServiceDescriptor> services) {
        List<ServiceDescriptor> copy = new ArrayList<>(services);
        copy.sort((left, right) -> left.serviceId.compareTo(right.serviceId));
        return copy;
    }
}
