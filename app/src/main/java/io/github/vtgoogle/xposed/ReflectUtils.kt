package io.github.vtgoogle.xposed

import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Modifier

/**
 * Null-safe reflection and logging helpers for Xposed hooks.
 */
object ReflectUtils {
    private const val TAG = "[VTGOOGLE] "

    fun log(message: String) {
        XposedBridge.log(TAG + message)
    }

    fun logError(message: String, t: Throwable) {
        XposedBridge.log("$TAG$message: $t")
    }

    fun findFieldByType(target: Any?, expectedType: Class<*>?): Any? {
        if (target == null || expectedType == null) return null
        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            for (field in cls.declaredFields) {
                if (expectedType.isAssignableFrom(field.type)) {
                    runCatching {
                        field.isAccessible = true
                        field.get(target)
                    }.getOrNull()?.let { return it }
                }
            }
            cls = cls.superclass
        }
        return null
    }

    fun findStaticFieldByType(ownerClass: Class<*>?, expectedType: Class<*>?): Any? {
        if (ownerClass == null || expectedType == null) return null
        for (field in ownerClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers) && expectedType.isAssignableFrom(field.type)) {
                runCatching {
                    field.isAccessible = true
                    field.get(null)
                }.getOrNull()?.let { return it }
            }
        }
        return null
    }

    fun getObjectFieldQuietly(target: Any?, fieldName: String): Any? {
        if (target == null) return null
        return runCatching { XposedHelpers.getObjectField(target, fieldName) }.getOrNull()
    }

    fun callMethodQuietly(target: Any?, methodName: String, vararg args: Any?): Any? {
        if (target == null) return null
        return runCatching { XposedHelpers.callMethod(target, methodName, *args) }.getOrNull()
    }

    fun getSystemProperty(classLoader: ClassLoader, key: String, defaultValue: String = ""): String {
        return runCatching {
            val spClass = XposedHelpers.findClass("android.os.SystemProperties", classLoader)
            (XposedHelpers.callStaticMethod(spClass, "get", key, defaultValue) as? String)
                ?: defaultValue
        }.getOrDefault(defaultValue)
    }
}
