package org.barqos.apps.core

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test
    fun `what the test program says becomes numbers beside Android's`() {
        fun of(vararg lines: String) = lines.fold(Speeds()) { speeds, line -> speeds.with(line) }
        val android = of("@single 400", "@multi 1600", "@video 200", "@files yes", "@files 4", "@64 yes", "@opengl slow", "MESA: warning", "@done", "@memory nan", "@start 0")
        assertEquals(mapOf("files" to Answer.YES, "64" to Answer.YES, "opengl" to Answer.SLOW), android.works)
        assertEquals(setOf(Measure.SINGLE, Measure.MULTI, Measure.VIDEO, Measure.FILES), android.speeds.keys)
        val windows = of("@single 200\r", "@multi 3200", "@video 200", "@files 0.04")
        assertEquals(0.5f, windows.beside(android, Measure.SINGLE)!!, 0.001f)
        assertNull(windows.beside(android, Measure.MEMORY))
        // Half as fast in one, twice in another; the many small files do not count.
        assertEquals(1f, windows.beside(android)!!, 0.001f)
        assertNull(of("@single 200").beside(android))
        // Without what the other one has it would look better than it is.
        assertNull(windows.beside(android.with("@graphics 60")))
        assertEquals(1f, windows.with("@graphics 60").beside(android)!!, 0.001f)
        val all = mapOf(Host.ANDROID to android, Host.WINDOWS to windows)
        assertEquals(all, SpeedsText.read(SpeedsText.of(all)))
        assertEquals(emptyMap<Host, Speeds>(), SpeedsText.read(""))
    }

    @Test
    fun `what lies beside an installer comes along, but not a whole drive`() {
        val drive = mapOf(
            "D:game" to listOf(Neighbors.Entry("D:game/Setup.exe", "Setup.exe", false, 10), Neighbors.Entry("D:game/Res", "Res", true, 0), Neighbors.Entry("D:game/Data1.bin", "Data1.bin", false, 30)),
            "D:game/Res" to listOf(Neighbors.Entry("D:game/Res/x", "x", true, 0), Neighbors.Entry("D:game/Res/a.png", "a.png", false, 5)),
            "D:game/Res/x" to listOf(Neighbors.Entry("D:game/Res/x/b", "b", false, 5)),
        )
        fun of(bytes: Long, count: Int) = Neighbors.of("D:game", bytes, count) { drive[it].orEmpty() }?.map { it.path }
        assertEquals(listOf("Setup.exe", "Res", "Data1.bin", "Res/x", "Res/a.png", "Res/x/b"), of(50, 6))
        assertNull(of(49, 6))
        assertNull(of(50, 5))
        assertEquals(emptyList<String>(), Neighbors.of("D:", 1, 1) { emptyList() }?.map { it.path })
    }

    @Test
    fun `the script's own lines and apt's percentages are understood, the rest is not`() {
        assertEquals(Line.Step("windows_folder"), Line.of("@step windows_folder\r"))
        assertEquals(Line.Failed("offline"), Line.of("@fail offline"))
        assertEquals(Line.Done, Line.of("@done"))
        assertEquals(Line.Next("mono.tar.xz"), Line.of("@share mono.tar.xz\r"))
        assertEquals(Line.Loaded(0.5f), Line.of("dlstatus:3:50.0000:Retrieving file 3 of 9 (2s remaining)"))
        assertEquals(Line.Worked(0.5f), Line.of("pmstatus:libc6:50.0000:Unpacking libc6:amd64 (2.43)"))
        assertEquals(Line.Worked(1f), Line.of("pmstatus:dpkg-exec:100.0000:Running dpkg"))
        assertEquals(Line.Worked(0.42f), Line.of("@part 0.420"))
        for (other in listOf("", "Setting up wine", "pmerror:wine:12.5:broken", "pmstatus:wine", "@part", "@part x", "@")) assertNull(other, Line.of(other))
    }

    @Test
    fun `one percentage for all that a setup does, and never back`() {
        val shares = Shares(listOf(Share("lists", 10, 0), Share("packages", 40, 20), Share("fonts", 5, 5), Share("folder", 0, 20)))
        assertEquals(0f, shares.take(Line.Next("lists")))
        assertEquals(0.05f, shares.take(Line.Loaded(0.5f)))
        assertEquals(0.1f, shares.take(Line.Next("packages")))
        assertEquals(0.5f, shares.take(Line.Loaded(1f)))
        // apt begins again at 0 when it calls dpkg once more.
        assertEquals(0.6f, shares.take(Line.Worked(0.5f)))
        assertEquals(0.6f, shares.take(Line.Worked(0f)))
        assertEquals(0.6f, shares.take(Line.Step("fonts")))
        // The fonts are there already: what comes after them counts them as done.
        assertEquals(0.8f, shares.take(Line.Next("folder")))
        assertEquals(1f, shares.take(Line.Worked(3f)))
        assertEquals("what is in no table changes nothing", 1f, shares.take(Line.Next("other")))
    }

    @Test
    fun `the list of what opens at the start is kept as it was`() {
        val list = listOf(StartupList.Entry("org.a/.Main", "تطبيق"), StartupList.Entry("entry:ubuntu/geany", "Ge\tany", isHidden = true, isOn = false))
        val again = StartupList.of(StartupList.text(list))
        assertEquals(listOf(list[0], list[1].copy(label = "Ge any")), again)
        assertEquals(emptyList<StartupList.Entry>(), StartupList.of(""))
        assertEquals("nothing twice", 1, StartupList.of(StartupList.text(list + list[0]) ).count { it.id == list[0].id })
    }

    @Test
    fun `everything that a script does is in its table, in the same order`() {
        val assets = File(System.getProperty("assets")!!)
        // barq-windows says the shares of its own part.
        val tool = Regex("say share (\\S+)").findAll(File(assets, "barq-windows").readText()).map { it.groupValues[1] }.toList()
        for (name in listOf("ubuntu", "windows", "mac", "deb", "packages")) {
            val text = File(assets, "$name.sh").readText()
            val table = Shares.of(text)
            assertTrue(name, table.size > 1 && table.sumOf { it.download + it.work } > 0)
            assertEquals(name, table.map { it.name }.distinct(), table.map { it.name })
            val body = text.substringAfter("\n'\n")
            val said = Regex("^\\s*share ([a-z0-9.]+)|\\s([a-z0-9_]+\\.(?:exe|dll|zip|whl|tar\\.xz|tar\\.gz|tar\\.zst))\\s|(windows prepare)", RegexOption.MULTILINE)
                .findAll(body.lineSequence().filterNot { it.trimStart().startsWith("#") }.joinToString("\n"))
                .flatMap { match -> if (match.groupValues[3].isEmpty()) listOf(match.groupValues[1] + match.groupValues[2]) else tool }
            assertEquals(name, table.map { it.name }, said.filter { word -> table.any { it.name == word } }.distinct().toList())
            assertEquals("$name: shares that are in no table", emptyList<String>(), Regex("^\\s*share ([a-z0-9.]+)", RegexOption.MULTILINE).findAll(body).map { it.groupValues[1] }.filter { word -> table.none { it.name == word } }.toList())
        }
    }

    @Test
    fun `lines come out whole, however the terminal cuts them`() {
        val lines = mutableListOf<String>()
        val reader = LineReader(lines::add)
        for (piece in listOf("@st", "ep packages\r\nعر", "بي\n", "last")) piece.toByteArray().let { reader.add(it, it.size) }
        // A letter of two bytes, cut in the middle.
        val letter = "ب\n".toByteArray()
        reader.finish()
        reader.add(letter, 1)
        reader.add(letter.copyOfRange(1, 3), 2)
        assertEquals(listOf("@step packages", "عربي", "last", "ب"), lines)
    }

    @Test
    fun `the newest build of the right release is taken`() {
        val index = """
            ubuntu;noble;amd64;default;20261226_07:42;/images/ubuntu/noble/amd64/default/20261226_07:42/
            ubuntu;resolute;amd64;cloud;20261226_07:42;/images/ubuntu/resolute/amd64/cloud/20261226_07:42/
            ubuntu;resolute;amd64;default;20261224_07:42;/images/ubuntu/resolute/amd64/default/20261224_07:42/
            ubuntu;resolute;amd64;default;20261225_07:42;/images/ubuntu/resolute/amd64/default/20261225_07:42/
            ubuntu;resolute;arm64;default;20261226_07:42;/images/ubuntu/resolute/arm64/default/20261226_07:42/
            broken line
        """.trimIndent()
        assertEquals("https://images.linuxcontainers.org/images/ubuntu/resolute/amd64/default/20261225_07:42/rootfs.tar.xz", Image.find(index, "ubuntu", "resolute")?.rootfs)
        assertNull(Image.find(index, "ubuntu", "jammy"))
    }

    @Test
    fun `the checksum of the right file is found`() {
        val sum = "fb182795e6a2f94fc08649cc494f9f488b904f71f25e25ad2810c4ae3cb65647"
        assertEquals(sum, Image.sumOf("${"0".repeat(64)}  rootfs.squashfs\n${sum.uppercase()}  rootfs.tar.xz\n"))
        assertEquals(sum, Image.sumOf("$sum *./rootfs.tar.xz"))
        assertNull(Image.sumOf("<html>not found</html>"))
    }

    @Test
    fun `any name becomes an account that Linux takes`() {
        assertEquals("ziad-ali", Names.accountOf("Ziad  Ali"))
        assertEquals("jose", Names.accountOf("José"))
        assertEquals("user", Names.accountOf("زياد"))
        assertEquals("user", Names.accountOf(null))
        assertEquals("pc", Names.accountOf("7 - PC"))
        assertEquals(32, Names.accountOf("a".repeat(80)).length)
    }

    @Test
    fun `files of the storage have a place in the container, others have none`() {
        assertEquals("/home/ana/Download/setup.exe", Names.inContainer("/storage/emulated/10/Download/setup.exe", 10, "/home/ana"))
        assertEquals("/mnt/android/تحميل/ملف.exe", Names.inContainer("/data/media/10/تحميل/ملف.exe", 10, "/mnt/android"))
        assertNull("another person's", Names.inContainer("/storage/emulated/11/a.exe", 10, "/home/ana"))
        assertEquals("a USB drive", "/media/1A2B-3C4D/Office/setup.exe", Names.inContainer("/storage/1A2B-3C4D/Office/setup.exe", 10, "/home/ana"))
        assertEquals("one from Windows", "/media/01D9A2B3C4D5E6F7/a.exe", Names.inContainer("/storage/01D9A2B3C4D5E6F7/a.exe", 10, "/home/ana"))
        assertNull("the documents, which are no drive", Names.onDrive("home", "Games"))
        assertNull("out of a drive", Names.inContainer("/storage/1A2B-3C4D/../../data/a", 10, "/home/ana"))
        assertNull("out of it again", Names.inContainer("/storage/emulated/10/../../data/system/a", 10, "/home/ana"))
        assertNull("the storage itself", Names.inContainer("/storage/emulated/10", 10, "/home/ana"))
    }

    @Test
    fun `a file's name says what it is`() {
        assertEquals(Kind.WINDOWS, Names.kindOf("Setup.EXE"))
        assertEquals(Kind.WINDOWS, Names.kindOf("a.b.msi"))
        assertEquals(Kind.DEB, Names.kindOf("code_1.99_amd64.deb"))
        assertEquals(Kind.OTHER, Names.kindOf("exe"))
        assertEquals(Kind.MAC, Names.kindOf("Firefox 146.dmg"))
        assertEquals(Kind.APPIMAGE, Names.kindOf("Shotcut-26.11.AppImage"))
        assertEquals("evil", Names.safe("../../.evil"))
        assertEquals("file", Names.safe("..."))
        // As long as a file system takes, in bytes, and still the same kind of file.
        val long = Names.safe("برنامج ".repeat(60) + ".exe")
        assertTrue(long, long.endsWith(".exe") && long.toByteArray().size in 190..200)
        assertTrue(Names.safe("\uD83D\uDE00".repeat(100)).let { it.toByteArray().size == 200 && it.length == 100 })
        assertEquals("a.b".repeat(70).take(200).length, Names.safe("a.b".repeat(70)).length)
    }

    @Test
    fun `a file whose name says nothing is known by how it begins`() {
        fun head(text: String) = text.toByteArray(Charsets.ISO_8859_1)
        assertEquals(Kind.WINDOWS, Names.kindOf(head("MZ\u0090\u0000")))
        assertEquals(Kind.MAC, Names.kindOf(head("xar!\u0000\u001c")))
        assertEquals(Kind.DEB, Names.kindOf(head("!<arch>\ndebian-binary   1410122664")))
        assertEquals(Kind.APPIMAGE, Names.kindOf(head("\u007fELF\u0002\u0001\u0001\u0000AI\u0002")))
        assertEquals(Kind.OTHER, Names.kindOf(head("\u007fELF\u0002\u0001\u0001\u0000\u0000\u0000\u0000")))
        assertEquals(Kind.OTHER, Names.kindOf(ByteArray(0)))
    }

    @Test
    fun `what was finished belongs to one container, not to all of its name`() {
        val mark = Mark("WINDOWS", "ubuntu", 5, 1766890000)
        assertEquals(mark, Mark.read(mark.toString()))
        assertTrue(mark.isOf("WINDOWS", "ubuntu", 1766890000))
        assertTrue(!mark.isOf("WINDOWS", "ubuntu", 1766890001))
        assertTrue(!mark.isOf("WINDOWS", "ubuntu-2604", 1766890000))
        // As earlier versions wrote them.
        assertEquals(Mark("UBUNTU", "ubuntu", 0, null), Mark.read("UBUNTU ubuntu"))
        assertTrue(Mark.read("WINDOWS ubuntu 4")!!.isOf("WINDOWS", "ubuntu", 1))
        assertNull(Mark.read("WINDOWS ubuntu five"))
        assertNull(Mark.read(""))
    }

    @Test
    fun `lines of the install service are read and written as it does`() {
        val line = Words.of("ADDON name=google-apps title=Google%20Play version=17%2E0 bundled=0\n")
        assertEquals("ADDON", line.word)
        assertEquals("Google Play", line.fields["title"])
        assertEquals("17.0", line.fields["version"])
        assertEquals("APPLY_PACKAGE locale=ar-EG\n", Words("APPLY_PACKAGE", mapOf("locale" to "ar-EG")).line())
        val odd = "a b=c%\n\u0628"
        assertEquals(odd, Words.of(Words("X", mapOf("key" to odd)).line()).fields["key"])
        assertEquals("ADDONS\n", Words("ADDONS").line())
        assertEquals("", Words.of("").word)
    }

    @Test
    fun `an add-on's tar has folders, labels, long names and whiteouts`() {
        val out = ByteArrayOutputStream()
        val long = "system/" + "folder/".repeat(20) + "file.xml"
        Tar(out).run {
            file("system/a.txt", "hello".toByteArray())
            file(long, ByteArray(512))
            hide("system/product/app/Old")
            finish()
        }
        val bytes = out.toByteArray()
        assertEquals(0, bytes.size % 512)
        val seen = entries(bytes)
        assertEquals(listOf(".", "system", "system/a.txt"), seen.take(3).map { it.path })
        assertEquals("hello", seen[2].content.decodeToString())
        assertEquals(512, seen.single { it.path == long }.content.size)
        assertEquals('3', seen.last().type)
        assertEquals("system/product/app/Old", seen.last().path)
        assertEquals(setOf("u:object_r:rootfs:s0"), seen.take(1).map { it.label }.toSet())
        assertEquals(setOf("u:object_r:system_file:s0"), seen.drop(1).map { it.label }.toSet())
        // Every folder once, before what is in it.
        assertEquals(seen.map { it.path }.distinct(), seen.map { it.path })
    }

    @Test
    fun `a tar is read file by file, long names too, and no further than wanted`() {
        val long = "system/lib64/arm64/" + "a".repeat(120) + ".so"
        val out = ByteArrayOutputStream()
        Tar(out).run {
            file("system/bin/short", "one".toByteArray())
            file(long, ByteArray(1000) { it.toByte() })
            file("system/last", byteArrayOf())
            finish()
        }
        val seen = mutableListOf<Pair<String, Int>>()
        Untar(out.toByteArray().inputStream()).each { path, size, content ->
            // What one does not read is passed over.
            if (path != "system/bin/short") assertEquals(size, content.readBytes().size.toLong())
            seen += path to size.toInt()
            true
        }
        assertEquals(listOf("system/bin/short" to 3, long to 1000, "system/last" to 0), seen)

        var first = ""
        Untar(out.toByteArray().inputStream()).each { path, _, _ ->
            first += path
            false
        }
        assertEquals("system/bin/short", first)
        // A download that ends in the middle is no whole file.
        assertThrows(EOFException::class.java) {
            Untar(out.toByteArray().copyOf(4 * 512 + 1).inputStream()).each { _, _, content -> content.readBytes().isNotEmpty() }
        }
    }

    @Test
    fun `a piece of a packed file unpacks without what is before it`() {
        val plain = ByteArray(3_000_000).also(Random(1)::nextBytes)
        val packed = ByteArrayOutputStream()
        // Blocks that begin at a whole byte, and may still repeat what came before them.
        val deflater = Deflater(6, true)
        val starts = mutableListOf<Pair<Long, Long>>()
        for (at in plain.indices step 100_000) {
            starts += packed.size().toLong() to at.toLong()
            deflater.setInput(plain, at, 100_000)
            val buffer = ByteArray(200_000)
            packed.write(buffer, 0, deflater.deflate(buffer, 0, buffer.size, Deflater.SYNC_FLUSH))
        }
        val (from, start) = starts[12]
        val piece = Piece(from, starts[20].first + 16, start, start + 40_000, start + 700_123)
        val out = ByteArrayOutputStream()
        piece.unpack(packed.toByteArray().inputStream(piece.from.toInt(), piece.size.toInt()), out::write)
        assertArrayEquals(plain.copyOfRange(1_240_000, 1_900_123), out.toByteArray())
        val short = piece.copy(end = start + 5_000_000)
        assertThrows(EOFException::class.java) { short.unpack(packed.toByteArray().inputStream(from.toInt(), 300_000)) { _, _, _ -> } }
    }

    @Test
    fun `an image gets a root folder with the wanted files only`() {
        val file = File.createTempFile("image", null)
        try {
            RandomAccessFile(file, "rw").use { image ->
                image.setLength(16384)
                image.seek(1032)
                image.write(3)
                Erofs.setRoot(image, mapOf("b.apk" to 70_000L, "a.xml" to 5L))
            }
            val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(2, bytes[1032].toInt())
            assertEquals(4096, bytes.getShort(1038) * 32)
            assertEquals(4, bytes.getShort(4096).toInt())
            val size = bytes.getInt(4096 + 8)
            val count = bytes.getShort(4128 + 8) / 12
            val names = (0 until count).map { i ->
                val from = bytes.getShort(4128 + i * 12 + 8)
                val to = if (i + 1 < count) bytes.getShort(4128 + (i + 1) * 12 + 8).toInt() else size
                bytes.getLong(4128 + i * 12) to String(bytes.array(), 4128 + from, to - from)
            }
            assertEquals(listOf(128L to ".", 128L to "..", 5L to "a.xml", 70_000L to "b.apk"), names)
        } finally {
            file.delete()
        }
    }

    private class Entry(val path: String, val type: Char, val label: String, val content: ByteArray)

    /** What a tar's reader makes of it. */
    private fun entries(bytes: ByteArray): List<Entry> {
        val found = mutableListOf<Entry>()
        var at = 0
        var more = emptyMap<String, String>()
        while (bytes[at] != 0.toByte()) {
            fun text(from: Int, length: Int) = bytes.copyOfRange(at + from, at + from + length).takeWhile { it != 0.toByte() }.toByteArray().decodeToString().trim()
            val sum = (0 until 512).sumOf { if (it in 148..155) 32 else bytes[at + it].toInt() and 0xff }
            assertEquals(sum, text(148, 8).toInt(8))
            val size = text(124, 12).toInt(8)
            val content = bytes.copyOfRange(at + 512, at + 512 + size)
            val type = bytes[at + 156].toInt().toChar()
            if (type == 'x') {
                more = content.decodeToString().trim('\n').split('\n').associate { line ->
                    assertEquals(line.substringBefore(' ').toInt(), line.toByteArray().size + 1)
                    line.substringAfter(' ').let { it.substringBefore('=') to it.substringAfter('=') }
                }
            } else {
                found += Entry(more.getValue("path"), type, more.getValue("SCHILY.xattr.security.selinux"), content)
            }
            at += 512 + (size + 511) / 512 * 512
        }
        return found
    }
}
