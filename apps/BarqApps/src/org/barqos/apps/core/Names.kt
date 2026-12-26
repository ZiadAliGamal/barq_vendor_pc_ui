package org.barqos.apps.core

/** What a file is to this app, by its name; the type that comes with it says no more than "a program". */
enum class Kind { WINDOWS, MAC, DEB, APPIMAGE, OTHER }

object Names {
    private val WINDOWS = setOf("exe", "msi", "bat", "cmd")
    private val MAC = setOf("dmg", "pkg")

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

    /** A name for a copy: no folders, not hidden, never empty. */
    fun safe(fileName: String): String =
        fileName.substringAfterLast('/').replace(Regex("[\u0000-\u001F]"), "").trimStart('.').take(200).ifEmpty { "file" }

    /**
     * Where the container sees a file of the person's storage: the storage is its /home/<user>. Null for a file elsewhere.
     */
    fun inContainer(path: String, userId: Int, home: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (!path.startsWith("/") || ".." in parts) return null
        val roots = listOf(listOf("storage", "emulated", "$userId"), listOf("data", "media", "$userId"), listOf("storage", "self", "primary"), listOf("sdcard"))
        val root = roots.firstOrNull { parts.size > it.size && parts.take(it.size) == it } ?: return null
        return (listOf(home.trimEnd('/')) + parts.drop(root.size)).joinToString("/")
    }
}
