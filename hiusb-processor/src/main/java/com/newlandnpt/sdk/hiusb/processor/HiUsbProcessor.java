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
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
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
    private static final String MODULE_INDEX = "META-INF/hiusb/modules.idx";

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
        generate(appElements, methodElements, roundEnvironment.getRootElements());
        return true;
    }

    private void generate(Set<? extends Element> appElements,
                          Set<? extends Element> methodElements,
                          Set<? extends Element> rootElements) {
        ModelScanner scanner = new ModelScanner(processingEnv);
        boolean failed = false;

        if (appElements.isEmpty()) {
            error(null, "no @HiUsbApp declared in this compilation unit");
            return;
        }
        if (appElements.size() > 1) {
            for (Element element : appElements) {
                error(element, "only one @HiUsbApp is allowed per APK");
            }
            return;
        }
        TypeElement appType = (TypeElement) appElements.iterator().next();
        String appId = Annotations.stringValue(appType, APP_ANNOTATION, "id", "");
        String appName = Annotations.stringValue(appType, APP_ANNOTATION, "name", "");
        String appVersion = Annotations.stringValue(appType, APP_ANNOTATION, "version", "1.0.0");
        String roleValue = Annotations.stringValue(appType, APP_ANNOTATION, "role", "DEVICE");
        boolean hostMode = "HOST".equals(roleValue);
        boolean appEnabled = Annotations.booleanValue(appType, APP_ANNOTATION, "enabled", true);

        if (appId.isEmpty()) {
            error(appType, "@HiUsbApp id must not be empty");
            failed = true;
        }
        if (appName.isEmpty()) {
            error(appType, "@HiUsbApp name must not be empty");
            failed = true;
        }
        if (appType.getKind() != ElementKind.CLASS) {
            error(appType, "@HiUsbApp must be declared on a class");
            failed = true;
        }
        if (appType.getModifiers().contains(Modifier.ABSTRACT)) {
            error(appType, "@HiUsbApp class must not be abstract");
            failed = true;
        }
        if (!appType.getTypeParameters().isEmpty()) {
            error(appType, "@HiUsbApp class must not be generic");
            failed = true;
        }
        if (!hasPublicNoArgConstructor(appType)) {
            error(appType, "@HiUsbApp class must provide a public no-arg constructor");
            failed = true;
        }

        Map<TypeElement, List<ExecutableElement>> serviceMethods = collectServices(appType, methodElements);
        List<ServiceDescriptor> services = new ArrayList<>();
        boolean enabled = appEnabled && !failed;

        for (Map.Entry<TypeElement, List<ExecutableElement>> entry : serviceMethods.entrySet()) {
            TypeElement serviceType = entry.getKey();
            if (!validateService(serviceType)) {
                failed = true;
                continue;
            }
            List<MethodDescriptor> methods = new ArrayList<>();
            if (!collectMethods(serviceType, entry.getValue(), scanner, methods)) {
                failed = true;
                continue;
            }
            if (methods.isEmpty()) {
                continue;
            }
            TypeElement implementation = null;
            if (!hostMode) {
                implementation = findImplementation(serviceType, rootElements);
                if (implementation == null) {
                    error(serviceType, "no implementation found for " + serviceType.getQualifiedName());
                    failed = true;
                    continue;
                }
            }
            String serviceId = serviceType.getQualifiedName().toString();
            ServiceDescriptor descriptor = new ServiceDescriptor(serviceType, implementation, serviceId, methods);
            if (enabled) {
                descriptor.fingerprint = Fingerprints.sha256(
                        Fingerprints.describeService(appId, serviceId, methods));
            }
            services.add(descriptor);
        }

        if (enabled && services.isEmpty()) {
            error(appType, "no @HiUsbMethod found for app " + appId);
            failed = true;
        }
        if (failed) {
            return;
        }

        List<ServiceDescriptor> effectiveServices = appEnabled ? services : new ArrayList<ServiceDescriptor>();
        String appFingerprint = Fingerprints.sha256(Fingerprints.describeApp(appId, effectiveServices));

        try {
            List<TypeModel> models = new ArrayList<>(scanner.models());
            for (TypeModel model : models) {
                AdapterGenerator.generate(ModuleGenerator.GENERATED_PACKAGE, model)
                        .writeTo(filer);
            }
            for (ServiceDescriptor service : effectiveServices) {
                ProxyGenerator.generate(ModuleGenerator.GENERATED_PACKAGE, appId, service)
                        .writeTo(filer);
            }
            ModuleGenerator.AppDescriptor descriptor = new ModuleGenerator.AppDescriptor(
                    appId, appName, appVersion, effectiveServices, appFingerprint, hostMode);
            ModuleGenerator.generate(descriptor, models).writeTo(filer);
            writeModuleIndex();
        } catch (IOException e) {
            error(appType, "failed to generate HiUsb sources: " + e.getMessage());
        }
    }

    private Map<TypeElement, List<ExecutableElement>> collectServices(TypeElement appType,
                                                                     Set<? extends Element> methodElements) {
        Map<TypeElement, List<ExecutableElement>> serviceMethods = new LinkedHashMap<>();
        for (TypeMirror declared : Annotations.typeList(appType, APP_ANNOTATION, "services")) {
            Element element = types.asElement(declared);
            if (!(element instanceof TypeElement) || element.getKind() != ElementKind.CLASS) {
                error(appType, "declared service must be a class: " + declared);
                continue;
            }
            TypeElement serviceType = (TypeElement) element;
            List<ExecutableElement> methods = annotatedMethodsOf(serviceType);
            if (methods.isEmpty()) {
                error(appType, "declared service has no @HiUsbMethod: " + serviceType.getQualifiedName());
                continue;
            }
            serviceMethods.put(serviceType, methods);
        }
        for (Map.Entry<TypeElement, List<ExecutableElement>> entry : groupByService(methodElements).entrySet()) {
            List<ExecutableElement> existing = serviceMethods.get(entry.getKey());
            if (existing == null) {
                serviceMethods.put(entry.getKey(), entry.getValue());
                continue;
            }
            for (ExecutableElement method : entry.getValue()) {
                if (!existing.contains(method)) {
                    existing.add(method);
                }
            }
        }
        return serviceMethods;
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
            String methodId = Annotations.stringValue(method, METHOD_ANNOTATION, "id", "");            if (methodId.isEmpty()) {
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

    private TypeElement findImplementation(TypeElement serviceType, Set<? extends Element> rootElements) {
        List<TypeElement> candidates = new ArrayList<>();
        Set<TypeElement> allTypes = new LinkedHashSet<>();
        for (Element root : rootElements) {
            collectTypes(root, allTypes);
        }
        for (TypeElement candidate : allTypes) {
            if (candidate.getKind() != ElementKind.CLASS) {
                continue;
            }
            if (candidate.getModifiers().contains(Modifier.ABSTRACT)) {
                continue;
            }
            if (candidate.equals(serviceType)) {
                continue;
            }
            if (types.isSubtype(candidate.asType(), serviceType.asType())) {
                candidates.add(candidate);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        if (candidates.size() > 1) {
            error(serviceType, "multiple implementations found for " + serviceType.getQualifiedName());
            return null;
        }
        TypeElement implementation = candidates.get(0);
        if (!hasPublicNoArgConstructor(implementation)) {
            error(implementation, "service implementation must provide a public no-arg constructor");
            return null;
        }
        return implementation;
    }

    private void collectTypes(Element element, Set<TypeElement> out) {
        if (element instanceof TypeElement) {
            out.add((TypeElement) element);
        }
        for (Element enclosed : element.getEnclosedElements()) {
            collectTypes(enclosed, out);
        }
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

    private void writeModuleIndex() throws IOException {
        FileObject resource = filer.createResource(StandardLocation.CLASS_OUTPUT, "", MODULE_INDEX);
        Writer writer = resource.openWriter();
        try {
            writer.write(ModuleGenerator.GENERATED_PACKAGE + "." + ModuleGenerator.MODULE_CLASS_NAME);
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
}
