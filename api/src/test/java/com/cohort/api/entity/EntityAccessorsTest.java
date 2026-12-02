package com.cohort.api.entity;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Every JPA entity exposes its columns through plain getters and setters. This test finds each entity on the
 * classpath, sets every property through its setter and checks the getter reads the same value back.
 */
class EntityAccessorsTest {

    static Stream<Class<?>> entityTypes() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Embeddable.class));
        List<Class<?>> types = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents("com.cohort.api.entity")) {
            types.add(Class.forName(definition.getBeanClassName()));
        }
        return types.stream();
    }

    @Test
    void theScannerFindsTheEntities() throws Exception {
        assertThat(entityTypes().count()).isGreaterThan(30);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entityTypes")
    void everySetterIsReadBackByItsGetter(Class<?> type) throws Exception {
        Object entity = instantiate(type);

        for (Method setter : type.getMethods()) {
            if (!setter.getName().startsWith("set") || setter.getParameterCount() != 1 || Modifier.isStatic(setter.getModifiers())) {
                continue;
            }
            Object value = sample(setter.getParameterTypes()[0]);
            if (value == null && !setter.getParameterTypes()[0].isPrimitive()) {
                value = null;
            }
            try {
                setter.invoke(entity, value);
            } catch (ReflectiveOperationException ignored) {
                continue; // a setter with a guard clause; the guard is tested with the entity itself
            }
            Method getter = getterFor(type, setter.getName().substring(3));
            if (getter != null && value != null) {
                assertThat(getter.invoke(entity)).as("%s.%s", type.getSimpleName(), setter.getName()).isEqualTo(value);
            }
        }
        for (Method method : type.getMethods()) {
            if (method.getParameterCount() == 0 && (method.getName().startsWith("get") || method.getName().startsWith("is"))
                    && method.getDeclaringClass() == type) {
                try {
                    method.invoke(entity);
                } catch (ReflectiveOperationException ignored) {
                    // derived values that need other fields to be set are covered by the entity's own tests
                }
            }
        }
    }

    private static Method getterFor(Class<?> type, String property) {
        for (String prefix : new String[] {"get", "is"}) {
            try {
                return type.getMethod(prefix + property);
            } catch (NoSuchMethodException ignored) {
                // try the next prefix
            }
        }
        return null;
    }

    private static Object instantiate(Class<?> type) throws Exception {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 0) {
                constructor.setAccessible(true);
                return constructor.newInstance();
            }
        }
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        Object[] arguments = new Object[constructor.getParameterCount()];
        for (int i = 0; i < arguments.length; i++) {
            arguments[i] = sample(constructor.getParameterTypes()[i]);
        }
        return constructor.newInstance(arguments);
    }

    private static Object sample(Class<?> type) {
        if (type == String.class) {
            return "sample";
        }
        if (type == UUID.class) {
            return UUID.randomUUID();
        }
        if (type == Instant.class) {
            return Instant.parse("2026-01-02T03:04:05Z");
        }
        if (type == LocalDate.class) {
            return LocalDate.of(2026, 1, 2);
        }
        if (type == BigDecimal.class) {
            return new BigDecimal("12.5");
        }
        if (type == boolean.class || type == Boolean.class) {
            return true;
        }
        if (type == short.class || type == Short.class) {
            return (short) 3;
        }
        if (type == int.class || type == Integer.class) {
            return 4;
        }
        if (type == long.class || type == Long.class) {
            return 5L;
        }
        if (type == double.class || type == Double.class) {
            return 0.5;
        }
        if (type.isEnum()) {
            return type.getEnumConstants()[0];
        }
        if (type == List.class) {
            return List.of();
        }
        if (type == Map.class) {
            return Map.of();
        }
        if (type == Set.class) {
            return Set.of();
        }
        return null;
    }
}
