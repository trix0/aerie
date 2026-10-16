package app.tasker.sessions.infrastructure

import java.lang.reflect.Proxy

/**
 * Creates an implementation of a JediTerm callback interface at runtime.
 *
 * JediTerm adds methods to interfaces such as `TerminalDisplay` between releases. A dynamic proxy
 * keeps this adapter compiling against any version: unknown methods get a neutral default.
 */
internal inline fun <reified T : Any> proxyOf(
    noinline handler: (method: String, args: Array<out Any?>) -> Any?,
): T {
    val type = T::class.java
    return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
        when (method.name) {
            "toString" -> "TaskerProxy(${type.simpleName})"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.getOrNull(0)
            else -> {
                val result = handler(method.name, args ?: emptyArray())
                val expected = method.returnType.kotlin.javaObjectType
                if (result != null && expected.isInstance(result)) result else defaultValue(method.returnType)
            }
        }
    } as T
}

internal fun defaultValue(type: Class<*>): Any? = when (type) {
    java.lang.Boolean.TYPE -> false
    Integer.TYPE -> 0
    java.lang.Long.TYPE -> 0L
    java.lang.Float.TYPE -> 0f
    java.lang.Double.TYPE -> 0.0
    java.lang.Short.TYPE -> 0.toShort()
    java.lang.Byte.TYPE -> 0.toByte()
    Character.TYPE -> '\u0000'
    String::class.java -> ""
    else -> null
}
