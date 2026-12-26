package org.barqos.apps.core

/** A root file system on images.linuxcontainers.org: [path] is its folder there. */
data class Image(val distro: String, val release: String, val path: String) {
    val rootfs get() = "$SERVER${path}rootfs.tar.xz"
    val sums get() = "$SERVER${path}SHA256SUMS"

    companion object {
        const val SERVER = "https://images.linuxcontainers.org"
        const val INDEX = "$SERVER/meta/1.0/index-system"

        /** The newest build of a release. A line: distro;release;architecture;variant;build;path. */
        fun find(index: String, distro: String, release: String): Image? = index.lineSequence()
            .map { it.trim().split(';') }
            .filter { it.size >= 6 && it[0] == distro && it[1] == release && it[2] == "amd64" && it[3] == "default" }
            .maxByOrNull { it[4] }
            ?.let { Image(distro, release, it[5]) }

        /** What `sha256sum` wrote about [file]. */
        fun sumOf(sums: String, file: String = "rootfs.tar.xz"): String? = sums.lineSequence()
            .map { it.trim().split(Regex("\\s+\\*?"), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("./") == file && it[0].matches(Regex("[0-9a-fA-F]{64}")) }
            ?.first()?.lowercase()
    }
}
