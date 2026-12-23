package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.util;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.comments.Comment;
import com.github.javaparser.ast.nodeTypes.NodeWithImplements;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Renders classes for the admin UI, from their source or, without one, from reflection.
 */
public class ClassUtils {
    private static final Logger logger = LoggerFactory.getLogger(ClassUtils.class);

    /**
     * @deprecated unused by the admin module.
     */
    @Deprecated(since = "5.1.0", forRemoval = true)
    public static Class<?> resolveClassWithAnn(Class<?> clazz, Class<? extends Annotation> annClass) {
        if (clazz == null) {
            return null;
        }
        if (clazz.isAnnotationPresent(annClass)) {
            return clazz;
        }
        return resolveClassWithAnn(clazz.getSuperclass(), annClass);
    }

    public static String classInfoToString(Class<?> clazz) {
        StringBuilder builder = new StringBuilder();

        buildAnnotation(builder, clazz.getAnnotations(), "");

        buildClassInfo(builder, clazz);

        Field[] declaredFields = clazz.getDeclaredFields();
        buildFieldInfo(builder, declaredFields);

        Method[] declaredMethods = clazz.getDeclaredMethods();
        if (declaredFields.length > 0 && declaredMethods.length > 0) {
            builder.append("\n\n");
        }
        buildMethodInfo(builder, declaredMethods, clazz.isInterface());

        if (declaredFields.length > 0 || declaredMethods.length > 0) {
            builder.append("\n");
        }
        builder.append("}\n");
        return builder.toString();
    }

    private static void buildAnnotation(StringBuilder builder, Annotation[] annotations, String prefix) {
        for (Annotation ann : annotations) {
            builder.append(prefix);
            // Use toString() to include attribute values, then simplify to short name
            String annStr = ann.toString();
            String fqn = ann.annotationType().getName();
            annStr = annStr.replace(fqn, ann.annotationType().getSimpleName());
            builder.append(annStr);
            builder.append("\n");
        }
    }

    private static void buildClassInfo(StringBuilder builder, Class<?> clazz) {
        // Build modifiers manually to avoid duplicating "interface"/"class" from Modifier.toString()
        int mods = clazz.getModifiers();
        if (Modifier.isPublic(mods)) builder.append("public ");

        if (clazz.isInterface()) {
            builder.append("interface ");
        } else {
            if (Modifier.isAbstract(mods)) builder.append("abstract ");
            builder.append("class ");
        }

        builder.append(clazz.getSimpleName());

        Class<?> superclass = clazz.getSuperclass();
        if (superclass != null && !superclass.equals(Object.class)) {
            builder.append(" extends ").append(superclass.getSimpleName());
        }

        Class<?>[] interfaces = clazz.getInterfaces();
        if (interfaces.length > 0) {
            builder.append(clazz.isInterface() ? " extends " : " implements ");
            for (int i = 0; i < interfaces.length; i++) {
                builder.append(interfaces[i].getSimpleName());
                if (i < interfaces.length - 1) {
                    builder.append(", ");
                }
            }
        }

        builder.append(" {\n");
    }

    private static void buildFieldInfo(StringBuilder builder, Field[] declaredFields) {
        String prefix = "    ";
        for (int i = 0; i < declaredFields.length; i++) {
            Field field = declaredFields[i];
            buildAnnotation(builder, field.getAnnotations(), prefix);

            builder.append(prefix);
            String fieldModifier = Modifier.toString(field.getModifiers()).trim();
            if (!fieldModifier.isBlank()) {
                builder.append(fieldModifier).append(" ");
            }

            String fieldType = field.getType().getSimpleName();
            builder.append(fieldType).append(" ");

            String fieldName = field.getName();
            builder.append(fieldName).append(";");

            if (i < declaredFields.length - 1) {
                builder.append("\n\n");
            }
        }
    }

    private static void buildMethodInfo(StringBuilder builder, Method[] declaredMethods, boolean isInterface) {
        String prefix = "    ";
        for (int i = 0; i < declaredMethods.length; i++) {
            Method method = declaredMethods[i];
            buildAnnotation(builder, method.getDeclaredAnnotations(), prefix);

            builder.append(prefix);
            // For interface methods, skip "public abstract" modifiers (they are implicit)
            if (!isInterface) {
                String methodModifier = Modifier.toString(method.getModifiers()).trim();
                if (!methodModifier.isBlank()) {
                    builder.append(methodModifier).append(" ");
                }
            }

            String returnType = method.getReturnType().getSimpleName();
            builder.append(returnType).append(" ");

            String methodName = method.getName();
            builder.append(methodName).append("(");

            Parameter[] parameters = method.getParameters();
            for (int j = 0; j < parameters.length; j++) {
                Parameter p = parameters[j];
                builder.append(p.getType().getSimpleName()).append(" ").append(p.getName());
                if (j < parameters.length - 1) {
                    builder.append(", ");
                }
            }

            // Interface abstract methods use ";", concrete methods use "{}"
            if (isInterface && Modifier.isAbstract(method.getModifiers())) {
                builder.append(");");
            } else {
                builder.append(") {}");
            }
            if (i < declaredMethods.length - 1) {
                builder.append("\n\n");
            }
        }
    }

    /**
     * Result holder for parsed class information.
     */
    public static class ClassInfoResult {
        private final String sourceCode;
        private final String comment;

        public ClassInfoResult(String sourceCode, String comment) {
            this.sourceCode = sourceCode;
            this.comment = comment;
        }

        public String getSourceCode() {
            return sourceCode;
        }

        public String getComment() {
            return comment;
        }
    }

    /**
     * Declaration and comment of the public top-level type of a source file.
     *
     * @param sourceCode the Java source code to parse
     * @return the declaration and its comment, both empty when there is no such type or the source cannot be parsed
     */
    public static ClassInfoResult parseClassInfo(String sourceCode) {
        return parseClassInfo(sourceCode, null);
    }

    /**
     * Declaration and comment of the type with the given simple name, which may be nested or not public.
     *
     * @param sourceCode the Java source code to parse
     * @param simpleName the type to look for, {@code null} for the public top-level type
     * @return the declaration and its comment, both empty when there is no such type or the source cannot be parsed
     */
    public static ClassInfoResult parseClassInfo(String sourceCode, String simpleName) {
        return findType(sourceCode, simpleName)
                .map(type -> new ClassInfoResult(type.toString(), type.getComment().map(Comment::asString).orElse("")))
                .orElseGet(() -> new ClassInfoResult("", ""));
    }

    /**
     * @deprecated Use {@link #parseClassInfo(String)} instead to avoid double parsing.
     */
    @Deprecated(since = "5.1.0", forRemoval = true)
    public static String getClass(String sourceCode) {
        return parseClassInfo(sourceCode).getSourceCode();
    }

    /**
     * @deprecated Use {@link #parseClassInfo(String)} instead to avoid double parsing.
     */
    @Deprecated(since = "5.1.0", forRemoval = true)
    public static String getClassComment(String sourceCode) {
        return parseClassInfo(sourceCode).getComment();
    }

    /**
     * The part of an implementation that belongs to one interface, see
     * {@link #transformSourceCodeWithInterface(String, String, Class)}; for the public top-level type of the source.
     */
    public static String transformSourceCodeWithInterface(String sourceCode, Class<?> iface) {
        return transformSourceCodeWithInterface(sourceCode, null, iface);
    }

    /**
     * The part of an implementation that belongs to one interface: other interfaces, fields, nested types and all
     * methods that do not implement the interface are left out.
     *
     * @param sourceCode the source of the implementation
     * @param simpleName the implementation class, {@code null} for the public top-level type
     * @param iface      the interface to keep
     * @return the reduced declaration, empty when the source cannot be parsed
     */
    public static String transformSourceCodeWithInterface(String sourceCode, String simpleName, Class<?> iface) {
        TypeDeclaration<?> type = findType(sourceCode, simpleName).orElse(null);
        if (type == null) {
            return "";
        }
        if (type instanceof NodeWithImplements<?> node
                && node.getImplementedTypes().stream().anyMatch(t -> isNamed(t, iface))) {
            node.getImplementedTypes().removeIf(t -> !isNamed(t, iface));
        }
        Set<MethodDeclaration> implementing = implementingMethods(type, iface);
        type.getMembers().removeIf(member -> member instanceof FieldDeclaration || member instanceof TypeDeclaration
                || member instanceof MethodDeclaration method && !implementing.contains(method));
        return type.toString();
    }

    private static boolean isNamed(ClassOrInterfaceType type, Class<?> clazz) {
        return type.getNameAsString().equals(clazz.getSimpleName());
    }

    /**
     * Matches by name and erased parameter types. The source may name a type argument where reflection sees the erased
     * type variable; when no overload matches exactly, the name and the number of parameters decide.
     */
    private static Set<MethodDeclaration> implementingMethods(TypeDeclaration<?> type, Class<?> iface) {
        // by identity: two equal declarations are still two members
        Set<MethodDeclaration> result = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Method method : iface.getMethods()) {
            List<MethodDeclaration> candidates = type.getMethods().stream()
                    .filter(MethodDeclaration::isPublic)
                    .filter(m -> m.getNameAsString().equals(method.getName()))
                    .filter(m -> m.getParameters().size() == method.getParameterCount())
                    .toList();
            List<String> erased = Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName).toList();
            List<MethodDeclaration> exact = candidates.stream()
                    .filter(m -> m.getParameters().stream().map(ClassUtils::erasedTypeName).toList().equals(erased))
                    .toList();
            result.addAll(exact.isEmpty() ? candidates : exact);
        }
        return result;
    }

    private static String erasedTypeName(com.github.javaparser.ast.body.Parameter parameter) {
        Type element = parameter.getType().getElementType();
        String name = element instanceof ClassOrInterfaceType type ? type.getNameAsString() : element.asString();
        return name + "[]".repeat(parameter.getType().getArrayLevel() + (parameter.isVarArgs() ? 1 : 0));
    }

    private static Optional<TypeDeclaration<?>> findType(String sourceCode, String simpleName) {
        // a parser per call: JavaParser is not thread-safe, and the results are cached by the callers
        JavaParser parser = new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21));
        ParseResult<CompilationUnit> result = parser.parse(sourceCode);
        if (!result.isSuccessful() || result.getResult().isEmpty()) {
            logger.debug("[Easy Extension] source of [{}] cannot be parsed: {}", simpleName, result.getProblems());
            return Optional.empty();
        }
        CompilationUnit unit = result.getResult().get();
        if (simpleName == null) {
            return unit.getTypes().stream().filter(TypeDeclaration::isPublic).findFirst();
        }
        for (TypeDeclaration<?> type : unit.findAll(TypeDeclaration.class)) {
            if (type.getNameAsString().equals(simpleName)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
