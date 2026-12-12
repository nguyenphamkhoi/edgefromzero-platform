package com.edgefromzero.common.openapi;

import com.edgefromzero.common.error.ErrorCode;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Every value of {@code code} the API can answer with: the codes of every public {@code ErrorCode} enum under a package.
 * The modules are found by scanning the class path, so {@code common} names none of them.
 */
public final class ErrorCodeCatalog {

    private ErrorCodeCatalog() {}

    public static SortedSet<String> codes(String basePackage) {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(ErrorCode.class));
        var codes = new TreeSet<String>();
        for (var candidate : scanner.findCandidateComponents(basePackage)) {
            var type =
                    ClassUtils.resolveClassName(candidate.getBeanClassName(), ErrorCodeCatalog.class.getClassLoader());
            if (type.isEnum() && Modifier.isPublic(type.getModifiers())) {
                Arrays.stream(type.getEnumConstants())
                        .map(constant -> ((ErrorCode) constant).code())
                        .forEach(codes::add);
            }
        }
        return codes;
    }
}
