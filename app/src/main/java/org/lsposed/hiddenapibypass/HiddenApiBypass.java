package org.lsposed.hiddenapibypass;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Small local stand-in for org.lsposed:http://hiddenapibypass used by the merged
 * Douyin sampling code. LSPosed already runs module code with framework access;
 * this resolves methods/constructors directly without requiring the extra AAR.
 */
public final class HiddenApiBypass {
    private HiddenApiBypass() {}

    public static Object invoke(Class<?> clazz, Object obj, String methodName, Object... args) throws Throwable {
        Method method = findMethod(clazz, obj == null ? null : obj.getClass(), methodName, args);
        method.setAccessible(true);
        return method.invoke(obj, args);
    }

    public static Object newInstance(Class<?> clazz, Object... args) throws Throwable {
        Constructor<?> best = null;
        for (Constructor<?> c : clazz.getDeclaredConstructors()) {
            if (matches(c.getParameterTypes(), args)) { best = c; break; }
        }
        if (best == null) throw new NoSuchMethodException(clazz.getName() + " constructor " + args.length);
        best.setAccessible(true);
        return best.newInstance(args);
    }

    public static boolean addHiddenApiExemptions(String... signaturePrefixes) {
        return true;
    }

    private static Method findMethod(Class<?> declared, Class<?> actual, String name, Object[] args) throws NoSuchMethodException {
        Method best = null;
        for (Class<?> c : new Class<?>[]{declared, actual}) {
            if (c == null) continue;
            for (Class<?> cur = c; cur != null && best == null; cur = cur.getSuperclass()) {
                for (Method m : cur.getDeclaredMethods()) {
                    if (m.getName().equals(name) && matches(m.getParameterTypes(), args)) { best = m; break; }
                }
            }
            if (best != null) break;
        }
        if (best == null) throw new NoSuchMethodException((declared != null ? declared.getName() : "null") + "." + name);
        return best;
    }

    private static boolean matches(Class<?>[] params, Object[] args) {
        if (params.length != args.length) return false;
        for (int i = 0; i < params.length; i++) {
            Object arg = args[i];
            Class<?> p = params[i];
            if (arg == null) { if (p.isPrimitive()) return false; continue; }
            if (p.isPrimitive()) {
                Class<?> boxed = boxed(p);
                if (!boxed.isInstance(arg)) return false;
            } else if (!p.isInstance(arg)) return false;
        }
        return true;
    }

    private static Class<?> boxed(Class<?> p) {
        if (p == int.class) return Integer.class;
        if (p == long.class) return Long.class;
        if (p == boolean.class) return Boolean.class;
        if (p == float.class) return Float.class;
        if (p == double.class) return Double.class;
        if (p == byte.class) return Byte.class;
        if (p == short.class) return Short.class;
        if (p == char.class) return Character.class;
        return p;
    }
}
