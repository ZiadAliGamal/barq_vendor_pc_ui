package org.barqos.apps.core

/** A line to or from the install service (pc-installd): a word, then key=value, with %XX for everything unusual. */
data class Words(val word: String, val fields: Map<String, String> = emptyMap()) {
    fun line(): String = (listOf(word) + fields.map { (key, value) -> "$key=${quoted(value)}" }).joinToString(" ") + "\n"

    companion object {
        fun of(line: String): Words {
            val parts = line.trim().split(' ').filter { it.isNotEmpty() }
            return Words(parts.firstOrNull().orEmpty(), parts.drop(1).associate { it.substringBefore('=') to plain(it.substringAfter('=', "")) })
        }

        private fun quoted(value: String) = value.toByteArray().joinToString("") { byte ->
            val code = byte.toInt() and 0xff
            if (code < 0x80 && (code.toChar().isLetterOrDigit() || code.toChar() in "._/:+,-")) code.toChar().toString() else "%%%02X".format(code)
        }

        private fun plain(value: String): String {
            val bytes = java.io.ByteArrayOutputStream()
            var at = 0
            while (at < value.length) {
                val code = if (value[at] == '%') value.substring(at + 1, minOf(at + 3, value.length)).toIntOrNull(16) else null
                if (code != null) bytes.write(code) else bytes.write(value[at].toString().toByteArray())
                at += if (code != null) 3 else 1
            }
            return bytes.toString(Charsets.UTF_8.name())
        }
    }
}
