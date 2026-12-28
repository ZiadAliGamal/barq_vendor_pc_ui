package org.barqos.apps.core

/** What a file is to this app, by its name; the type that comes with it says no more than "a program". */
enum class Kind { WINDOWS, MAC, DEB, APPIMAGE, OTHER }

object Names {
    private const val MOST_BYTES = 200
    private val WINDOWS = setOf("exe", "msi", "bat", "cmd")
    private val MAC = setOf("dmg", "pkg")
    private val DRIVE = Regex("[0-9A-Fa-f]+(-[0-9A-Fa-f]+)+|[0-9A-Fa-f]{16}")

    fun kindOf(fileName: String): Kind = when (fileName.substringAfterLast('.', "").lowercase()) {
        in WINDOWS -> Kind.WINDOWS
        in MAC -> Kind.MAC
        "deb" -> Kind.DEB
        "appimage" -> Kind.APPIMAGE
        else -> Kind.OTHER
    }

    /** The account in the container, from the name of the person's account here: letters and digits of any keyboard become valid. */
    fun accountOf(name: String?): String {
        val plain = java.text.Normalizer.normalize(name.orEmpty().lowercase(), java.text.Normalizer.Form.NFD)
        val valid = plain.replace(Regex("[\\s.]+"), "-").replace(Regex("[^a-z0-9_-]"), "").trim('-').trimStart { it.isDigit() || it == '-' }
        return valid.take(32).ifEmpty { "user" }
    }

    /** The same for a file whose name does not say it, by its first bytes. */
    fun kindOf(head: ByteArray): Kind {
        fun has(at: Int, text: String) = head.size >= at + text.length && text.indices.all { head[at + it] == text[it].code.toByte() }
        return when {
            has(0, "MZ") -> Kind.WINDOWS
            has(0, "xar!") -> Kind.MAC
            has(0, "!<arch>\ndebian-binary") -> Kind.DEB
            has(0, "\u007fELF") && has(8, "AI") -> Kind.APPIMAGE
            else -> Kind.OTHER
        }
    }

    /**
     * A name for a copy: no folders, not hidden, never empty. A file system takes 255 bytes, which are half as many letters in most
     * languages; what is too long loses letters before the dot, since what is after it says what the file is.
     */
    fun safe(fileName: String): String {
        val name = fileName.substringAfterLast('/').replace(Regex("[\u0000-\u001F]"), "").trimStart('.').ifEmpty { "file" }
        val kind = name.substringAfterLast('.', "").takeIf { it.length in 1..12 }?.let { ".$it" }.orEmpty()
        var first = name.removeSuffix(kind)
        while ((first + kind).toByteArray().size > MOST_BYTES) first = first.dropLast(if (first.last().isLowSurrogate()) 2 else 1)
        return first + kind
    }

    /** A place on a USB drive or a memory card; null when [drive] is not the name of one. */
    fun onDrive(drive: String, inside: String): String? = if (DRIVE.matches(drive)) "/media/$drive/$inside" else null

    /**
     * Where the container sees a file: the person's storage is its /home/<user>, and a USB drive or a memory card is in its /media,
     * by the name that Android has for it. Null for a file elsewhere.
     */
    fun inContainer(path: String, userId: Int, home: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (!path.startsWith("/") || ".." in parts) return null
        val roots = listOf(listOf("storage", "emulated", "$userId"), listOf("data", "media", "$userId"), listOf("storage", "self", "primary"), listOf("sdcard"))
        if (parts.size > 2 && parts[0] == "storage") onDrive(parts[1], parts.drop(2).joinToString("/"))?.let { return it }
        val root = roots.firstOrNull { parts.size > it.size && parts.take(it.size) == it } ?: return null
        return (listOf(home.trimEnd('/')) + parts.drop(root.size)).joinToString("/")
    }
}
