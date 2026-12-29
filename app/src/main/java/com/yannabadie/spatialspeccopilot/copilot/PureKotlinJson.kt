package com.yannabadie.spatialspeccopilot.copilot

import java.util.Locale

internal object PureKotlinJson {

    sealed interface JsonValue {
        fun asObjectOrThrow(message: String): JsonObject =
            this as? JsonObject ?: throw IllegalArgumentException(message)
    }

    data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue {
        fun containsKey(key: String): Boolean = fields.containsKey(key)

        fun requireObject(key: String): JsonObject =
            (fields[key] as? JsonObject) ?: throw IllegalArgumentException("Missing/invalid object '$key'")

        fun requireArray(key: String): List<JsonValue> =
            (fields[key] as? JsonArray)?.items
                ?: throw IllegalArgumentException("Missing/invalid array '$key'")

        fun requireString(key: String): String =
            (fields[key] as? JsonString)?.value
                ?: throw IllegalArgumentException("Missing/invalid string '$key'")

        fun optionalNonBlankString(vararg keys: String): String? {
            for (key in keys) {
                val value = (fields[key] as? JsonString)?.value?.trim()
                if (!value.isNullOrEmpty()) return value
            }
            return null
        }

        fun requireBoolean(vararg keys: String): Boolean =
            optionalBoolean(*keys)
                ?: throw IllegalArgumentException("Missing/invalid boolean in ${keys.joinToString()}")

        fun optionalBoolean(vararg keys: String): Boolean? {
            for (key in keys) {
                val value = fields[key] ?: continue
                if (value is JsonBool) return value.value
                throw IllegalArgumentException("Invalid boolean type for '$key'")
            }
            return null
        }

        fun requireFiniteFloat(vararg keys: String): Float =
            optionalFiniteFloat(*keys)
                ?: throw IllegalArgumentException("Missing/invalid number in ${keys.joinToString()}")

        fun optionalFiniteFloat(vararg keys: String): Float? {
            for (key in keys) {
                val value = fields[key] ?: continue
                val num = (value as? JsonNumber)?.value
                    ?: throw IllegalArgumentException("Invalid numeric type for '$key'")
                val f = num.toFloat()
                if (!f.isFinite()) throw IllegalArgumentException("Non-finite float for '$key'")
                return f
            }
            return null
        }
    }

    data class JsonArray(val items: List<JsonValue>) : JsonValue
    data class JsonString(val value: String) : JsonValue
    data class JsonNumber(val value: Double) : JsonValue
    data class JsonBool(val value: Boolean) : JsonValue
    data object JsonNull : JsonValue

    fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        value.forEach { ch ->
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    class DuplicateKeyException(val key: String) :
        IllegalArgumentException("Duplicate JSON key '$key'")

    class NestingTooDeepException :
        IllegalArgumentException("JSON nesting exceeds 16 levels")

    class NonFiniteNumberException(val raw: String) :
        IllegalArgumentException("Non-finite JSON number '$raw'")

    const val MAX_STRICT_NESTING: Int = 16

    fun parse(input: String, strict: Boolean = false): JsonValue {
        val parser = Parser(input, strict)
        val root = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw IllegalArgumentException("Unexpected trailing JSON content at index ${parser.pos}")
        }
        return root
    }

    private class Parser(private val src: String, private val strict: Boolean = false) {
        var pos: Int = 0
            private set
        private var depth: Int = 0

        private fun enterContainer() {
            if (!strict) return
            depth++
            if (depth > MAX_STRICT_NESTING) throw NestingTooDeepException()
        }

        private fun leaveContainer() {
            if (strict) depth--
        }

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (isAtEnd()) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonString(parseString())
                't' -> parseLiteral("true", JsonBool(true))
                'f' -> parseLiteral("false", JsonBool(false))
                'n' -> parseLiteral("null", JsonNull)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected JSON token '$ch' at index $pos")
            }
        }

        private fun parseObject(): JsonObject {
            expect('{')
            enterContainer()
            try {
                skipWhitespace()
                val map = linkedMapOf<String, JsonValue>()
                if (peek() == '}') {
                    pos++
                    return JsonObject(map)
                }
                while (true) {
                    skipWhitespace()
                    if (peek() != '"') throw IllegalArgumentException("Expected string key at index $pos")
                    val key = parseString()
                    if (strict && map.containsKey(key)) throw DuplicateKeyException(key)
                    skipWhitespace()
                    expect(':')
                    val value = parseValue()
                    map[key] = value
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            return JsonObject(map)
                        }
                        else -> throw IllegalArgumentException("Expected ',' or '}' in object at index $pos")
                    }
                }
            } finally {
                leaveContainer()
            }
        }

        private fun parseArray(): JsonArray {
            expect('[')
            enterContainer()
            try {
                skipWhitespace()
                val list = mutableListOf<JsonValue>()
                if (peek() == ']') {
                    pos++
                    return JsonArray(list)
                }
                while (true) {
                    list += parseValue()
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        ']' -> {
                            pos++
                            return JsonArray(list)
                        }
                        else -> throw IllegalArgumentException("Expected ',' or ']' in array at index $pos")
                    }
                }
            } finally {
                leaveContainer()
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (isAtEnd()) throw IllegalArgumentException("Unterminated string escape")
                        val esc = src[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("Invalid unicode escape at index $pos")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val codePoint = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid hex unicode '$hex'")
                                sb.append(codePoint.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc' at index ${pos - 1}")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("Unescaped control char in JSON string")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): JsonNumber {
            val start = pos
            if (peek() == '-') pos++
            if (isAtEnd()) throw IllegalArgumentException("Invalid JSON number at $start")
            if (peek() == '0') {
                pos++
            } else if (peek() in '1'..'9') {
                while (!isAtEnd() && peek() in '0'..'9') pos++
            } else {
                throw IllegalArgumentException("Invalid JSON number at $start")
            }
            if (!isAtEnd() && peek() == '.') {
                pos++
                if (isAtEnd() || peek() !in '0'..'9') {
                    throw IllegalArgumentException("Invalid JSON fraction at $pos")
                }
                while (!isAtEnd() && peek() in '0'..'9') pos++
            }
            if (!isAtEnd() && (peek() == 'e' || peek() == 'E')) {
                pos++
                if (!isAtEnd() && (peek() == '+' || peek() == '-')) pos++
                if (isAtEnd() || peek() !in '0'..'9') {
                    throw IllegalArgumentException("Invalid JSON exponent at $pos")
                }
                while (!isAtEnd() && peek() in '0'..'9') pos++
            }
            val rawNum = src.substring(start, pos)
            val parsed = rawNum.toDoubleOrNull()
                ?: throw IllegalArgumentException("Unparseable JSON number '$rawNum'")
            if (strict && !parsed.isFinite()) throw NonFiniteNumberException(rawNum)
            return JsonNumber(parsed)
        }

        private fun parseLiteral(expected: String, value: JsonValue): JsonValue {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at index $pos")
            }
            pos += expected.length
            return value
        }

        private fun expect(ch: Char) {
            if (isAtEnd() || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at index $pos")
            }
            pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null
    }
}
