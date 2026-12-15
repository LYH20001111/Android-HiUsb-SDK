package com.newlandnpt.sdk.hiusb.processor;

import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;
import com.squareup.javapoet.TypeVariableName;
import com.squareup.javapoet.WildcardTypeName;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Modifier;

final class ModuleGenerator {

    static final String GENERATED_PACKAGE = "com.newlandnpt.sdk.hiusb.generated";
    static final String MODULE_CLASS_NAME = "HiUsbGeneratedModule";

    private static final ClassName HIUSB_MODULE =
            ClassName.get("com.newlandnpt.sdk.hiusb.serialization", "HiUsbModule");
    private static final ClassName SERVICES_TYPE =
            ClassName.get("com.newlandnpt.sdk.hiusb.api.service", "HiUsbServices");
    private static final ClassName SERVICE_INFO =
            ClassName.get("com.newlandnpt.sdk.hiusb.api.model", "HiUsbServiceInfo");
    private static final ClassName CALLBACK =
            ClassName.get("com.newlandnpt.sdk.hiusb.api.listener", "HiUsbCallback");
    private static final ClassName INVOKER =
            ClassName.get("com.newlandnpt.sdk.hiusb.api.spi", "HiUsbInvoker");
    private static final ClassName PAYLOAD_CODEC =
            ClassName.get("com.newlandnpt.sdk.hiusb.serialization", "PayloadCodec");
    private static final ClassName MOSHI = ClassName.get("com.squareup.moshi", "Moshi");

    private ModuleGenerator() {
    }

    static JavaFile generate(AppDescriptor app, List<TypeModel> models) {
        TypeName genericServices = WildcardTypeName.subtypeOf(SERVICES_TYPE);
        TypeVariableName typeVariable = TypeVariableName.get("T", SERVICES_TYPE);

        TypeSpec.Builder builder = TypeSpec.classBuilder(MODULE_CLASS_NAME)
                .addModifiers(Modifier.PUBLIC, Modifier.FINAL)
                .addSuperinterface(HIUSB_MODULE)
                .addField(FieldSpec.builder(String.class, "APP_ID", Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$S", app.appId)
                        .build())
                .addField(FieldSpec.builder(String.class, "APP_NAME", Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$S", app.appName)
                        .build())
                .addField(FieldSpec.builder(String.class, "APP_VERSION", Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$S", app.appVersion)
                        .build())
                .addField(FieldSpec.builder(String.class, "APP_FINGERPRINT", Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$S", app.appFingerprint)
                        .build())
                .addField(FieldSpec.builder(ParameterizedTypeName.get(ClassName.get(List.class), SERVICE_INFO),
                                "SERVICES", Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL)
                        .initializer("$L", servicesInitializer(app))
                        .build());

        builder.addMethod(MethodSpec.methodBuilder("appId")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return APP_ID")
                .build());
        builder.addMethod(MethodSpec.methodBuilder("appName")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return APP_NAME")
                .build());
        builder.addMethod(MethodSpec.methodBuilder("appVersion")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return APP_VERSION")
                .build());
        builder.addMethod(MethodSpec.methodBuilder("appFingerprint")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return APP_FINGERPRINT")
                .build());
        builder.addMethod(MethodSpec.methodBuilder("services")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(ParameterizedTypeName.get(ClassName.get(List.class), SERVICE_INFO))
                .addStatement("return SERVICES")
                .build());

        MethodSpec.Builder supportsProxy = MethodSpec.methodBuilder("supportsProxy")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(TypeName.BOOLEAN)
                .addParameter(ParameterizedTypeName.get(ClassName.get(Class.class),
                        WildcardTypeName.subtypeOf(SERVICES_TYPE)), "serviceType");
        for (ServiceDescriptor service : app.services) {
            supportsProxy.addStatement("if (serviceType == $T.class) return true", ClassName.get(service.serviceType));
        }
        supportsProxy.addStatement("return false");
        builder.addMethod(supportsProxy.build());

        MethodSpec.Builder createProxy = MethodSpec.methodBuilder("createProxy")
                .addAnnotation(Override.class)
                .addAnnotation(AnnotationSpecHolder.suppressUnchecked())
                .addModifiers(Modifier.PUBLIC)
                .addTypeVariable(typeVariable)
                .returns(typeVariable)
                .addParameter(ParameterizedTypeName.get(ClassName.get(Class.class), typeVariable), "serviceType")
                .addParameter(INVOKER, "invoker");
        for (ServiceDescriptor service : app.services) {
            createProxy.beginControlFlow("if (serviceType == $T.class)", ClassName.get(service.serviceType))
                    .addStatement("return (T) new $T(invoker)",
                            ClassName.get(GENERATED_PACKAGE, ProxyGenerator.proxyClassName(service)))
                    .endControlFlow();
        }
        createProxy.addStatement("return null");
        builder.addMethod(createProxy.build());

        MethodSpec.Builder createService = MethodSpec.methodBuilder("createService")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(SERVICES_TYPE)
                .addParameter(String.class, "serviceId");
        if (app.hostMode) {
            createService.addStatement("return null");
        } else {
            for (ServiceDescriptor service : app.services) {
                if (service.implementationType == null) {
                    continue;
                }
                createService.beginControlFlow("if ($S.equals(serviceId))", service.serviceId)
                        .addStatement("return new $T()", ClassName.get(service.implementationType))
                        .endControlFlow();
            }
            createService.addStatement("return null");
        }
        builder.addMethod(createService.build());

        MethodSpec.Builder dispatch = MethodSpec.methodBuilder("dispatch")
                .addAnnotation(Override.class)
                .addAnnotation(AnnotationSpecHolder.suppressUnchecked())
                .addModifiers(Modifier.PUBLIC)
                .returns(TypeName.BOOLEAN)
                .addParameter(String.class, "serviceId")
                .addParameter(String.class, "methodId")
                .addParameter(SERVICES_TYPE, "target")
                .addParameter(PAYLOAD_CODEC, "codec")
                .addParameter(ParameterizedTypeName.get(ClassName.get(Map.class), ClassName.get(String.class),
                        ClassName.get(Object.class)), "payload")
                .addParameter(ParameterizedTypeName.get(CALLBACK, WildcardTypeName.subtypeOf(Object.class)), "callback");
        if (app.hostMode) {
            dispatch.addStatement("return false");
            builder.addMethod(dispatch.build());
        } else {
            for (ServiceDescriptor service : app.services) {
                ClassName serviceClass = ClassName.get(service.serviceType);
                dispatch.beginControlFlow("if ($S.equals(serviceId))", service.serviceId)
                        .addStatement("$T service = ($T) target", serviceClass, serviceClass);
                for (MethodDescriptor method : service.methods) {
                    dispatch.beginControlFlow("if ($S.equals(methodId))", method.methodId);
                    CodeBlock request = CodeBlock.of("($T) codec.fromPayload(payload, $T.class)",
                            TypeName.get(method.requestType.mirror),
                            AdapterGenerator.boxedTypeName(method.requestType));
                    CodeBlock responseCallback = CodeBlock.of("($T) callback",
                            ParameterizedTypeName.get(CALLBACK, AdapterGenerator.boxedTypeName(method.responseType)));
                    dispatch.addStatement("service.$L($L, $L)", method.methodName, request, responseCallback)
                            .addStatement("return true")
                            .endControlFlow();
                }
                dispatch.addStatement("return false")
                        .endControlFlow();
            }
            dispatch.addStatement("return false");
            builder.addMethod(dispatch.build());
        }

        MethodSpec.Builder registerAdapters = MethodSpec.methodBuilder("registerAdapters")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(TypeName.VOID)
                .addParameter(MOSHI.nestedClass("Builder"), "builder");
        for (TypeModel model : models) {
            registerAdapters.addStatement("builder.add($T.FACTORY)",
                    ClassName.get(GENERATED_PACKAGE, AdapterGenerator.adapterClassName(model)));
        }
        builder.addMethod(registerAdapters.build());

        return JavaFile.builder(GENERATED_PACKAGE, builder.build())
                .addFileComment("Generated by HiUsb SDK. Do not modify.")
                .skipJavaLangImports(true)
                .build();
    }

    private static CodeBlock servicesInitializer(AppDescriptor app) {
        CodeBlock.Builder args = CodeBlock.builder();
        List<ServiceDescriptor> sorted = ServiceDescriptor.sortedCopy(app.services);
        for (int i = 0; i < sorted.size(); i++) {
            ServiceDescriptor service = sorted.get(i);
            if (i > 0) {
                args.add(", ");
            }
            CodeBlock methods = methodsInitializer(service.methods);
            args.add("new $T($S, $S, $S, $L)", SERVICE_INFO, service.serviceId, service.serviceId,
                    service.fingerprint, methods);
        }
        return CodeBlock.of("$T.unmodifiableList($T.<$T>asList($L))",
                ClassName.get(Collections.class), ClassName.get(Arrays.class), SERVICE_INFO, args.build());
    }

    private static CodeBlock methodsInitializer(List<MethodDescriptor> methods) {
        List<String> ids = new ArrayList<>();
        for (MethodDescriptor method : MethodDescriptor.sortedCopy(methods)) {
            ids.add(method.methodId);
        }
        CodeBlock.Builder builder = CodeBlock.builder()
                .add("$T.<$T>asList(", ClassName.get(Arrays.class), ClassName.get(String.class));
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                builder.add(", ");
            }
            builder.add("$S", ids.get(i));
        }
        return builder.add(")").build();
    }

    static final class AppDescriptor {

        final String appId;
        final String appName;
        final String appVersion;
        final List<ServiceDescriptor> services;
        final String appFingerprint;
        final boolean hostMode;

        AppDescriptor(String appId,
                      String appName,
                      String appVersion,
                      List<ServiceDescriptor> services,
                      String appFingerprint,
                      boolean hostMode) {
            this.appId = appId;
            this.appName = appName;
            this.appVersion = appVersion;
            this.services = services;
            this.appFingerprint = appFingerprint;
            this.hostMode = hostMode;
        }
    }

    static Map<String, TypeModel> sortedModels(List<TypeModel> models) {
        Map<String, TypeModel> sorted = new LinkedHashMap<>();
        List<TypeModel> copy = new ArrayList<>(models);
        copy.sort((left, right) -> left.qualifiedName().compareTo(right.qualifiedName()));
        for (TypeModel model : copy) {
            sorted.put(model.qualifiedName(), model);
        }
        return sorted;
    }
}
