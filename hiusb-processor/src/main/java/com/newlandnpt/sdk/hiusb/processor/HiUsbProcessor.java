package com.newlandnpt.sdk.hiusb.processor;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Filer;
import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;

@SupportedAnnotationTypes({
        HiUsbProcessor.APP_ANNOTATION,
        HiUsbProcessor.METHOD_ANNOTATION
})
public final class HiUsbProcessor extends AbstractProcessor {

    static final String APP_ANNOTATION = "com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp";
    static final String METHOD_ANNOTATION = "com.newlandnpt.sdk.hiusb.api.annotation.HiUsbMethod";

    private static final String SERVICES_TYPE = "com.newlandnpt.sdk.hiusb.api.service.HiUsbServices";
    private static final String REQUEST_TYPE = "com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest";
    private static final String RESPONSE_TYPE = "com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse";
    private static final String CALLBACK_TYPE = "com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback";

    /**
     * SDK 契约类是否已经在依赖（AAR 或 hiusb-api 模块）中提供。
     */
    private static final String PRECOMPILED_CONTRACT =
            Generated.PACKAGE + "." + Generated.CONTRACT_CLASS;

    private Types types;
    private Elements elements;
    private Messager messager;
    private Filer filer;
    private boolean processed;

    @Override
    public synchronized void init(ProcessingEnvironment processingEnvironment) {
        super.init(processingEnvironment);
        this.types = processingEnvironment.getTypeUtils();
        this.elements = processingEnvironment.getElementUtils();
        this.messager = processingEnvironment.getMessager();
        this.filer = processingEnvironment.getFiler();
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnvironment) {
        if (processed) {
            return false;
        }
        TypeElement appAnnotation = elements.getTypeElement(APP_ANNOTATION);
        TypeElement methodAnnotation = elements.getTypeElement(METHOD_ANNOTATION);
        if (appAnnotation == null || methodAnnotation == null) {
            return false;
        }
        Set<? extends Element> appElements = roundEnvironment.getElementsAnnotatedWith(appAnnotation);
        Set<? extends Element> methodElements = roundEnvironment.getElementsAnnotatedWith(methodAnnotation);
        if (appElements.isEmpty() && methodElements.isEmpty()) {
            return false;
        }
        processed = true;
        generate(appElements, methodElements);
        return true;
    }

    private void generate(Set<? extends Element> appElements, Set<? extends Element> methodElements) {
        ModelScanner contractScanner = new ModelScanner(processingEnv);
        boolean failed = false;
        boolean contractPrecompiled = elements.getTypeElement(PRECOMPILED_CONTRACT) != null;

        List<ServiceDescriptor> contractServices = new ArrayList<>();
        for (Map.Entry<TypeElement, List<ExecutableElement>> entry : groupByService(methodElements).entrySet()) {
            TypeElement serviceType = entry.getKey();
            if (!validateService(serviceType)) {
                failed = true;
                continue;
            }
            List<MethodDescriptor> methods = new ArrayList<>();
            if (!collectMethods(serviceType, entry.getValue(), contractScanner, methods)) {
                failed = true;
                continue;
            }
            if (methods.isEmpty()) {
                continue;
            }
            String serviceId = serviceType.getQualifiedName().toString();
            ServiceDescriptor descriptor = new ServiceDescriptor(serviceType, null, serviceId, methods);
            descriptor.fingerprint = Fingerprints.sha256(Fingerprints.describeService(serviceId, methods));
            contractServices.add(descriptor);
        }
        if (contractScanner.failed()) {
            failed = true;
        }

        Map<String, AppAccumulator> appMap = new LinkedHashMap<>();
        if (!appElements.isEmpty()) {
            ModelScanner appScanner = new ModelScanner(processingEnv);
            for (Element element : appElements) {
                if (!(element instanceof TypeElement)) {
                    error(element, "@HiUsbApp must be declared on a class");
                    failed = true;
                    continue;
                }
                TypeElement appType = (TypeElement) element;
                if (!collectApp(appType, appMap, appScanner)) {
                    failed = true;
                }
            }
            if (appScanner.failed()) {
                failed = true;
            }
        }

        if (failed) {
            return;
        }

        List<AppsGenerator.AppDescriptor> apps = new ArrayList<>();
        for (AppAccumulator accumulator : appMap.values()) {
            if (accumulator.services.isEmpty()) {
                error(null, "app has no service: " + accumulator.appId);
                return;
            }
            String fingerprint = Fingerprints.sha256(Fingerprints.describeApp(accumulator.services));
            apps.add(new AppsGenerator.AppDescriptor(accumulator.appId, accumulator.appName,
                    accumulator.appVersion, accumulator.services, fingerprint));
        }

        try {
            if (!contractServices.isEmpty()) {
                List<TypeModel> models = new ArrayList<>(contractScanner.models());
                for (TypeModel model : models) {
                    AdapterGenerator.generate(Generated.PACKAGE, model).writeTo(filer);
                }
                for (ServiceDescriptor service : contractServices) {
                    ProxyGenerator.generate(Generated.PACKAGE, service).writeTo(filer);
                }
                String contractClass = contractPrecompiled
                        ? Generated.APP_CONTRACT_CLASS : Generated.CONTRACT_CLASS;
                String index = contractPrecompiled
                        ? Generated.APP_CONTRACT_INDEX : Generated.CONTRACT_INDEX;
                ContractGenerator.generate(Generated.PACKAGE, contractClass, contractServices, models)
                        .writeTo(filer);
                writeIndex(index, Generated.PACKAGE + "." + contractClass);
            }
            if (!apps.isEmpty()) {
                AppsGenerator.generate(Generated.PACKAGE, Generated.APPS_CLASS, apps).writeTo(filer);
                writeIndex(Generated.APPS_INDEX, Generated.PACKAGE + "." + Generated.APPS_CLASS);
            }
        } catch (IOException e) {
            error(null, "failed to generate HiUsb sources: " + e.getMessage());
            return;
        }
        if (contractServices.isEmpty() && apps.isEmpty()) {
            error(null, "no @HiUsbMethod found, nothing to generate");
        }
    }

    private boolean collectApp(TypeElement appType,
                               Map<String, AppAccumulator> appMap,
                               ModelScanner scanner) {
        String appId = Annotations.stringValue(appType, APP_ANNOTATION, "id", "");
        String appName = Annotations.stringValue(appType, APP_ANNOTATION, "name", "");
        String appVersion = Annotations.stringValue(appType, APP_ANNOTATION, "version", "1.0.0");
        boolean enabled = Annotations.booleanValue(appType, APP_ANNOTATION, "enabled", true);

        boolean valid = true;
        if (appId.isEmpty()) {
            error(appType, "@HiUsbApp id must not be empty");
            valid = false;
        }
        if (appName.isEmpty()) {
            error(appType, "@HiUsbApp name must not be empty");
            valid = false;
        }
        if (appType.getKind() != ElementKind.CLASS) {
            error(appType, "@HiUsbApp must be declared on a class");
            return false;
        }
        if (appType.getModifiers().contains(Modifier.ABSTRACT)) {
            error(appType, "@HiUsbApp class must not be abstract");
            return false;
        }
        if (!appType.getTypeParameters().isEmpty()) {
            error(appType, "@HiUsbApp class must not be generic");
            return false;
        }
        if (!hasPublicNoArgConstructor(appType)) {
            error(appType, "@HiUsbApp class must provide a public no-arg constructor");
            return false;
        }
        if (!valid) {
            return false;
        }
        if (!enabled) {
            return true;
        }

        List<TypeElement> serviceTypes = declaredServiceTypes(appType);
        if (serviceTypes.isEmpty()) {
            serviceTypes.addAll(deriveServices(appType));
        }
        if (serviceTypes.isEmpty()) {
            error(appType, "@HiUsbApp class must implement a HiUsbServices subclass or declare services");
            return false;
        }

        AppAccumulator accumulator = appMap.get(appId);
        if (accumulator == null) {
            accumulator = new AppAccumulator(appId, appName, appVersion);
            appMap.put(appId, accumulator);
        }

        boolean collected = true;
        for (TypeElement serviceType : serviceTypes) {
            if (!validateService(serviceType)) {
                collected = false;
                continue;
            }
            if (!types.isSubtype(appType.asType(), serviceType.asType())) {
                error(appType, "@HiUsbApp class must implement " + serviceType.getQualifiedName());
                collected = false;
                continue;
            }
            String serviceId = serviceType.getQualifiedName().toString();
            if (accumulator.hasService(serviceId)) {
                continue;
            }
            List<MethodDescriptor> methods = new ArrayList<>();
            if (!collectMethods(serviceType, annotatedMethodsOf(serviceType), scanner, methods)) {
                collected = false;
                continue;
            }
            if (methods.isEmpty()) {
                continue;
            }
            ServiceDescriptor descriptor = new ServiceDescriptor(serviceType, appType, serviceId, methods);
            descriptor.fingerprint = Fingerprints.sha256(Fingerprints.describeService(serviceId, methods));
            accumulator.services.add(descriptor);
        }
        return collected;
    }

    private List<TypeElement> declaredServiceTypes(TypeElement appType) {
        List<TypeElement> serviceTypes = new ArrayList<>();
        for (TypeMirror declared : Annotations.typeList(appType, APP_ANNOTATION, "services")) {
            Element element = types.asElement(declared);
            if (!(element instanceof TypeElement) || element.getKind() != ElementKind.CLASS) {
                error(appType, "declared service must be a class: " + declared);
                continue;
            }
            serviceTypes.add((TypeElement) element);
        }
        return serviceTypes;
    }

    private List<TypeElement> deriveServices(TypeElement appType) {
        List<TypeElement> serviceTypes = new ArrayList<>();
        TypeMirror superMirror = appType.getSuperclass();
        while (superMirror != null && superMirror.getKind() == TypeKind.DECLARED) {
            TypeElement superElement = (TypeElement) ((DeclaredType) superMirror).asElement();
            if (superElement.getQualifiedName().contentEquals("java.lang.Object")) {
                break;
            }
            if (!annotatedMethodsOf(superElement).isEmpty()) {
                serviceTypes.add(superElement);
            }
            superMirror = superElement.getSuperclass();
        }
        return serviceTypes;
    }

    private List<ExecutableElement> annotatedMethodsOf(TypeElement serviceType) {
        List<ExecutableElement> methods = new ArrayList<>();
        for (Element member : elements.getAllMembers(serviceType)) {
            if (member.getKind() != ElementKind.METHOD) {
                continue;
            }
            if (!Annotations.has(member, METHOD_ANNOTATION)) {
                continue;
            }
            methods.add((ExecutableElement) member);
        }
        return methods;
    }

    private Map<TypeElement, List<ExecutableElement>> groupByService(Set<? extends Element> methodElements) {
        Map<TypeElement, List<ExecutableElement>> grouped = new LinkedHashMap<>();
        for (Element element : methodElements) {
            if (!(element instanceof ExecutableElement)) {
                continue;
            }
            ExecutableElement method = (ExecutableElement) element;
            Element enclosing = method.getEnclosingElement();
            if (!(enclosing instanceof TypeElement)) {
                continue;
            }
            TypeElement serviceType = (TypeElement) enclosing;
            List<ExecutableElement> methods = grouped.get(serviceType);
            if (methods == null) {
                methods = new ArrayList<>();
                grouped.put(serviceType, methods);
            }
            methods.add(method);
        }
        return grouped;
    }

    private boolean validateService(TypeElement serviceType) {
        boolean valid = true;
        if (serviceType.getKind() != ElementKind.CLASS) {
            error(serviceType, "service must be an abstract class");
            return false;
        }
        if (!serviceType.getModifiers().contains(Modifier.PUBLIC)) {
            error(serviceType, "service must be public");
            valid = false;
        }
        if (!serviceType.getModifiers().contains(Modifier.ABSTRACT)) {
            error(serviceType, "service must be abstract");
            valid = false;
        }
        if (!serviceType.getTypeParameters().isEmpty()) {
            error(serviceType, "generic service is not supported");
            valid = false;
        }
        TypeElement servicesSuper = elements.getTypeElement(SERVICES_TYPE);
        if (servicesSuper == null || !types.isSubtype(serviceType.asType(), servicesSuper.asType())) {
            error(serviceType, "service must extend " + SERVICES_TYPE);
            valid = false;
        }
        if (!serviceType.getNestingKind().name().equals("TOP_LEVEL")) {
            error(serviceType, "nested service is not supported");
            valid = false;
        }
        return valid;
    }

    private boolean collectMethods(TypeElement serviceType,
                                   List<ExecutableElement> annotatedMethods,
                                   ModelScanner scanner,
                                   List<MethodDescriptor> methods) {
        boolean valid = true;
        Set<String> methodIds = new LinkedHashSet<>();
        Set<String> methodNames = new LinkedHashSet<>();
        TypeElement requestSuper = elements.getTypeElement(REQUEST_TYPE);
        TypeElement responseSuper = elements.getTypeElement(RESPONSE_TYPE);
        for (ExecutableElement method : annotatedMethods) {
            String methodId = Annotations.stringValue(method, METHOD_ANNOTATION, "id", "");
            if (methodId.isEmpty()) {
                error(method, "@HiUsbMethod id must not be empty");
                valid = false;
                continue;
            }
            if (!methodIds.add(methodId)) {
                error(method, "duplicate @HiUsbMethod id: " + methodId);
                valid = false;
                continue;
            }
            String methodName = method.getSimpleName().toString();
            if (!methodNames.add(methodName)) {
                error(method, "method overload is not supported: " + methodName);
                valid = false;
                continue;
            }
            if (!method.getModifiers().contains(Modifier.PUBLIC)
                    || !method.getModifiers().contains(Modifier.ABSTRACT)) {
                error(method, "remote method must be public abstract");
                valid = false;
                continue;
            }
            if (method.getReturnType().getKind() != TypeKind.VOID) {
                error(method, "remote method must return void");
                valid = false;
                continue;
            }
            if (!method.getTypeParameters().isEmpty()) {
                error(method, "generic remote method is not supported");
                valid = false;
                continue;
            }
            List<? extends VariableElement> parameters = method.getParameters();
            if (parameters.size() != 2) {
                error(method, "remote method must declare exactly one request and one callback");
                valid = false;
                continue;
            }
            TypeMirror requestMirror = parameters.get(0).asType();
            if (requestSuper == null || !types.isSubtype(types.erasure(requestMirror), requestSuper.asType())) {
                error(method, "first parameter must extend " + REQUEST_TYPE);
                valid = false;
                continue;
            }
            TypeMirror responseMirror = callbackResponseType(parameters.get(1).asType(), method);
            if (responseMirror == null) {
                valid = false;
                continue;
            }
            if (responseSuper == null
                    || !types.isSubtype(types.erasure(responseMirror), responseSuper.asType())) {
                error(method, "callback response type must extend " + RESPONSE_TYPE);
                valid = false;
                continue;
            }
            TypeModel requestType = scanner.scan(requestMirror, method);
            TypeModel responseType = scanner.scan(responseMirror, method);
            if (requestType.kind != TypeModel.Kind.MODEL || responseType.kind != TypeModel.Kind.MODEL) {
                error(method, "request and response must be concrete model classes");
                valid = false;
                continue;
            }
            methods.add(new MethodDescriptor(methodId, methodName, requestType, responseType));
        }
        return valid && !scanner.failed();
    }

    private TypeMirror callbackResponseType(TypeMirror callbackMirror, ExecutableElement method) {
        if (callbackMirror.getKind() != TypeKind.DECLARED) {
            error(method, "second parameter must be " + CALLBACK_TYPE);
            return null;
        }
        DeclaredType declared = (DeclaredType) callbackMirror;
        TypeElement callbackElement = (TypeElement) declared.asElement();
        if (!callbackElement.getQualifiedName().contentEquals(CALLBACK_TYPE)) {
            error(method, "second parameter must be " + CALLBACK_TYPE);
            return null;
        }
        List<? extends TypeMirror> arguments = declared.getTypeArguments();
        if (arguments.size() != 1) {
            error(method, "callback must declare a concrete response type");
            return null;
        }
        TypeMirror responseMirror = arguments.get(0);
        if (responseMirror.getKind() == TypeKind.WILDCARD || responseMirror.getKind() == TypeKind.TYPEVAR) {
            error(method, "callback response type must be concrete");
            return null;
        }
        return responseMirror;
    }

    private boolean hasPublicNoArgConstructor(TypeElement type) {
        for (Element enclosed : type.getEnclosedElements()) {
            if (enclosed.getKind() != ElementKind.CONSTRUCTOR) {
                continue;
            }
            ExecutableElement constructor = (ExecutableElement) enclosed;
            if (constructor.getParameters().isEmpty()
                    && constructor.getModifiers().contains(Modifier.PUBLIC)) {
                return true;
            }
        }
        return false;
    }

    private void writeIndex(String indexPath, String className) throws IOException {
        FileObject resource = filer.createResource(StandardLocation.CLASS_OUTPUT, "", indexPath);
        Writer writer = resource.openWriter();
        try {
            writer.write(className);
            writer.write("\n");
        } finally {
            writer.close();
        }
    }

    private void error(Element element, String message) {
        if (element == null) {
            messager.printMessage(Diagnostic.Kind.ERROR, message);
        } else {
            messager.printMessage(Diagnostic.Kind.ERROR, message, element);
        }
    }

    private static final class AppAccumulator {

        final String appId;
        final String appName;
        final String appVersion;
        final List<ServiceDescriptor> services = new ArrayList<>();

        AppAccumulator(String appId, String appName, String appVersion) {
            this.appId = appId;
            this.appName = appName;
            this.appVersion = appVersion;
        }

        boolean hasService(String serviceId) {
            for (ServiceDescriptor service : services) {
                if (service.serviceId.equals(serviceId)) {
                    return true;
                }
            }
            return false;
        }
    }
}
