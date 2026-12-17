package com.ssevban.mailspringmobile.core

/**
 * Builds JSON text the way JavaScript's JSON.stringify does: keys in insertion order, "/"
 * and non-ASCII left as is. org.json reorders keys and escapes "/", and the tracking token
 * and account id are hashed or compared against what the desktop produced.
 */
object Json {
    fun quote(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }

    fun stringify(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Boolean -> value.toString()
        is Int, is Long -> value.toString()
        is Double -> if (value % 1.0 == 0.0 && Math.abs(value) < 1e15) value.toLong().toString() else value.toString()
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> quote(k.toString()) + ":" + stringify(v) }
        is List<*> -> value.joinToString(",", "[", "]") { stringify(it) }
        else -> throw IllegalArgumentException("Cannot serialize ${value::class}")
    }
}
