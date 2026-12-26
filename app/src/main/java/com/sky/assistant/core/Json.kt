package com.sky.assistant.core

/** Small strict JSON reader/writer, so the core can be tested without Android. */
object Json {
    fun parse(s: String): Any? {
        val p = Parser(s)
        val v = p.value(0)
        p.space()
        require(p.i == s.length) { "trailing data" }
        return v
    }

    fun write(v: Any?): String = when (v) {
        null -> "null"
        is String -> buildString {
            append('"')
            for (c in v) when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
            append('"')
        }
        is Number, is Boolean -> v.toString()
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { write(it.key.toString()) + ":" + write(it.value) }
        is Iterable<*> -> v.joinToString(",", "[", "]") { write(it) }
        else -> write(v.toString())
    }

    private class Parser(val s: String) {
        var i = 0
        fun space() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun eat(c: Char) { space(); require(i < s.length && s[i] == c) { "expected $c" }; i++ }
        fun peek(): Char { space(); require(i < s.length) { "unexpected end" }; return s[i] }

        fun value(depth: Int): Any? {
            require(depth < 20) { "too deep" }
            return when (peek()) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> num()
            }
        }

        fun obj(depth: Int): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            eat('{')
            if (peek() == '}') { i++; return m }
            while (true) {
                require(peek() == '"') { "key expected" }
                val k = str()
                eat(':')
                require(!m.containsKey(k)) { "duplicate key" }
                m[k] = value(depth + 1)
                if (peek() == ',') { i++; continue }
                eat('}')
                return m
            }
        }

        fun arr(depth: Int): List<Any?> {
            val l = ArrayList<Any?>()
            eat('[')
            if (peek() == ']') { i++; return l }
            while (true) {
                l.add(value(depth + 1))
                if (peek() == ',') { i++; continue }
                eat(']')
                return l
            }
        }

        fun str(): String {
            eat('"')
            val b = StringBuilder()
            while (true) {
                require(i < s.length) { "open string" }
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c != '\\') { b.append(c); continue }
                require(i < s.length) { "bad escape" }
                when (val e = s[i++]) {
                    'n' -> b.append('\n')
                    't' -> b.append('\t')
                    'r' -> b.append('\r')
                    'b' -> b.append('\b')
                    'f' -> b.append('\u000c')
                    'u' -> { require(i + 4 <= s.length); b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    '"', '\\', '/' -> b.append(e)
                    else -> throw IllegalArgumentException("bad escape")
                }
            }
        }

        fun word(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "bad value" }; i += w.length; return v }

        fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "-+.eE")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDouble()
        }
    }
}
