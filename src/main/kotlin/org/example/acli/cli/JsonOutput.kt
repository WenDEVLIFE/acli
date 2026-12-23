package org.example.acli.cli

/** Minimal, deterministic JSON value model used for machine-readable CLI output. */
internal sealed interface JsonValue {
    fun render(): String
}

private data class JsonObjectValue(val fields: List<Pair<String, JsonValue>>) : JsonValue {
    override fun render(): String = buildString {
        append('{')
        fields.forEachIndexed { index, (key, value) ->
            if (index > 0) {
                append(',')
            }
            append(JsonStringValue(key).render())
            append(':')
            append(value.render())
        }
        append('}')
    }
}

private data class JsonArrayValue(val items: List<JsonValue>) : JsonValue {
    override fun render(): String = items.joinToString(prefix = "[", postfix = "]", separator = ",") { it.render() }
}

private data class JsonStringValue(val value: String) : JsonValue {
    override fun render(): String = buildString {
        append('"')
        for (char in value) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') {
                    append("\\u")
                    append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
        append('"')
    }
}

private data class JsonNumberValue(val value: Int) : JsonValue {
    override fun render(): String = value.toString()
}

private data class JsonBooleanValue(val value: Boolean) : JsonValue {
    override fun render(): String = value.toString()
}

private object JsonNullValue : JsonValue {
    override fun render(): String = "null"
}

/** Small builder for deterministic, compact JSON (no pretty-printing or decorative styling). */
internal object Json {
    fun obj(vararg fields: Pair<String, JsonValue>): JsonValue = JsonObjectValue(fields.toList())

    fun obj(fields: List<Pair<String, JsonValue>>): JsonValue = JsonObjectValue(fields)

    fun arr(items: List<JsonValue>): JsonValue = JsonArrayValue(items)

    fun str(value: String): JsonValue = JsonStringValue(value)

    fun num(value: Int): JsonValue = JsonNumberValue(value)

    fun bool(value: Boolean): JsonValue = JsonBooleanValue(value)

    fun nullableStr(value: String?): JsonValue = value?.let { str(it) } ?: nullValue

    fun nullableNum(value: Int?): JsonValue = value?.let { num(it) } ?: nullValue

    val nullValue: JsonValue = JsonNullValue
}
