package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

final class ActivityProbe {
    enum State { CLEAR, PROTECTED, UNKNOWN }
    record Result(String provider, State state, String coverage) {}

    @FunctionalInterface
    interface Check {
        boolean protectedNow() throws ReflectiveOperationException;
    }

    private ActivityProbe() {}

    static Result verdict(String provider, String coverage, boolean authoritativeWhenFalse, Check... checks) {
        if (checks.length == 0) return new Result(provider, State.UNKNOWN, coverage);
        boolean missing = !authoritativeWhenFalse;
        for (var check : checks) {
            try {
                if (check.protectedNow()) return new Result(provider, State.PROTECTED, coverage);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                missing = true;
            }
        }
        return new Result(provider, missing ? State.UNKNOWN : State.CLEAR, coverage);
    }

    static boolean allows(List<Result> results) {
        return results.stream().allMatch(result -> result.state() == State.CLEAR);
    }

    static Method publicStatic(ClassLoader loader, String className, String name, Class<?> result, Class<?>... parameters)
            throws ReflectiveOperationException {
        var owner = Class.forName(className, false, loader);
        var method = owner.getMethod(name, parameters);
        if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != result) {
            throw new NoSuchMethodException(className + "." + name + " signature");
        }
        return method;
    }
}
