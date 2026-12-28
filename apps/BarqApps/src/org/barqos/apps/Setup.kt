package org.barqos.apps

import android.content.Context
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.os.UserManager
import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.barqos.apps.core.Image
import org.barqos.apps.core.Line
import org.barqos.apps.core.Names
import org.barqos.apps.core.Share
import org.barqos.apps.core.Shares
import org.tukaani.xz.SeekableFileInputStream
import org.tukaani.xz.SeekableXZInputStream

/** What this app turns on. Windows and Mac programs run inside the Ubuntu one, so it comes along with them; the first two are parts of the system. */
enum class Part { GOOGLE, ARM, UBUNTU, WINDOWS, MAC }

sealed interface State {
    /** Not known yet. */
    data object Looking : State

    data object Off : State

    /**
     * [step] is a name in strings.xml (step_…); [done] is how much of the whole setup is behind it, 0 to 1 (core/Shares.kt). With
     * [isUpdate] it was there before, and what is installed goes on working meanwhile.
     */
    data class Working(val step: String, val done: Float, val isUpdate: Boolean = false) : State

    /** [reason] is a name in strings.xml (failure_…). */
    data class Failed(val reason: String) : State

    data object On : State

    /** On, and this version of the app brings a newer one of it. */
    data object Old : State

    /** The computer has to start again before it is [isOn] or off. */
    data class Restart(val isOn: Boolean) : State

    val isUsable get() = this is On || this is Old

    /** Programs open, also while a setup brings what is new. */
    val opensPrograms get() = isUsable || this is Working && isUpdate
}

/** Stops a setup, with the name of the reason. */
class SetupFailure(val reason: String) : IOException(reason)

/**
 * Makes the Ubuntu container and puts what Windows programs need into it. One at a time, in SetupService. What was finished is
 * kept when a later step fails, and the next try goes on from there. What is a part of the system is in AddOn.kt.
 */
object Setup {
    const val RELEASE = "resolute"
    private const val TAG = "BarqApps"
    private const val NAME = "ubuntu"
    private const val WATCH_AFTER_MS = 3_000L
    private const val FALLBACK_NAME = "ubuntu-2604"

    /** Free space that a setup must find, in megabytes: what it leaves on the disk, and room for the downloads. */
    private val SPACE = mapOf(Part.GOOGLE to 1_000L, Part.ARM to 500L, Part.UBUNTU to 2_000L, Part.WINDOWS to 5_000L, Part.MAC to 4_500L)

    /** The same when it is there already and only gets what is new. */
    private const val SPACE_FOR_NEW = 1_500L

    /** Counts up when windows.sh or a file it uses changes, so that a set up one gets the new ones. */
    private const val WINDOWS_VERSION = 5

    /** The same for mac.sh and barq-mac. */
    private const val MAC_VERSION = 4

    /** What a new container needs before the scripts: Ubuntu's image, and sound and graphics from the Terminal's service. */
    private val IMAGE = listOf(Share("image", 131, 0), Share("unpack", 0, 40))
    private val SOUND = listOf(Share("sound", 0, 225))

    /** What the scripts find in /usr/local/lib/barq: the name there, and the one in assets/. */
    private val UBUNTU_TOOLS = mapOf("awake.py" to "barq-awake.py")
    private val MAC_TOOLS = UBUNTU_TOOLS + mapOf("barq-mac" to "barq-mac", "mend.py" to "barq-mend.py", "mac-parts.tar.xz" to "mac-parts.tar.xz")
    private val TOOLS = UBUNTU_TOOLS + mapOf(
        "barq-windows" to "barq-windows", "barq-windows.asc" to "barq-windows.asc", "fonts.py" to "barq-fonts.py", "look.py" to "barq-look.py",
        "names.py" to "barq-names.py", "net.py" to "barq-net.py", "mended.tar.xz" to "mended.tar.xz",
    )

    private val known = MutableStateFlow(Part.entries.associateWith<Part, State> { State.Looking })
    val states: StateFlow<Map<Part, State>> = known
    @Volatile private var stopper = Containers.Stopper()

    private fun show(part: Part, state: State) = known.update { it + (part to state) }

    /** What the pages and the notification show of a setup that runs. */
    private class Progress(private val part: Part, private val shares: Shares, private val isUpdate: Boolean) {
        private var step = "prepare"

        fun step(name: String) {
            step = name
            tell()
        }

        fun begin(share: String) = take(Line.Next(share))

        fun take(line: Line) {
            if (line is Line.Step) step = line.name
            shares.take(line)
            tell()
        }

        private fun tell() = show(part, State.Working(step, shares.done, isUpdate))
    }

    // ---- what is there ----

    /** The container this app uses: the Ubuntu of [RELEASE], also when the person made it in the Terminal. */
    fun container(): Container? = Containers.list().filter { it.distro == "ubuntu" && it.release == RELEASE }
        .sortedBy { it.name != NAME && it.name != FALLBACK_NAME }.firstOrNull()

    /** Looks what is turned on, unless something is being turned on right now. Blocks. */
    fun look(context: Context) {
        val container = runCatching { container() }.onFailure { Log.w(TAG, "containers: $it") }.getOrNull()
        val done = finished(context)
        for (part in Part.entries) {
            if (known.value[part] is State.Working) continue
            val addOn = AddOn.of(part)
            val now = when {
                addOn != null -> addOn.look()
                container == null -> State.Off
                mark(part, container) in done -> State.On
                done.any { it.startsWith("$part ${container.name}") } -> State.Old
                else -> State.Off
            }
            known.update { all -> if (now == State.Off && all[part] is State.Failed) all else all + (part to now) }
        }
    }

    private fun preferences(context: Context) = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
    private fun finished(context: Context): Set<String> = preferences(context).getStringSet("finished", emptySet()).orEmpty()
    private fun mark(part: Part, container: Container) = "$part ${container.name}" + when (part) {
        Part.WINDOWS -> " $WINDOWS_VERSION"
        Part.MAC -> " $MAC_VERSION"
        else -> ""
    }
    private fun keep(context: Context, part: Part, container: Container) {
        val others = finished(context).filterNot { it.startsWith("$part ${container.name}") }
        preferences(context).edit().putStringSet("finished", (others + mark(part, container)).toSet()).apply()
    }

    // ---- turning on ----

    /** Everything that [part] needs. Ends in On, Failed or, stopped by the person, Off. */
    suspend fun turnOn(context: Context, part: Part) = withContext(Dispatchers.IO) {
        stopper = Containers.Stopper()
        val wasThere = known.value.getValue(part).isUsable
        show(part, State.Working("prepare", 0f, wasThere))
        val result = runCatching {
            if (freeMegabytes() < (if (wasThere) SPACE_FOR_NEW else SPACE.getValue(part))) throw SetupFailure("space")
            AddOn.of(part)?.let { addOn -> return@runCatching addOn.add(context, stopper) { step, done -> show(part, State.Working(step, done)) } }
            val there = container()
            val isReady = there != null && mark(Part.UBUNTU, there) in finished(context)
            val progress = Progress(part, Shares(buildList {
                if (there == null) addAll(IMAGE)
                if (!isReady) addAll(SOUND + sharesOf(context, "ubuntu"))
                if (part == Part.WINDOWS) addAll(sharesOf(context, "windows"))
                if (part == Part.MAC) addAll(sharesOf(context, "mac"))
            }), wasThere)
            val container = there ?: makeContainer(context, progress)
            if (!isReady) {
                progress.step("sound")
                progress.begin("sound")
                provision(context, container, progress)
                sendTools(context, container, UBUNTU_TOOLS)
                script(context, container, "ubuntu", stopper = stopper, onLine = progress::take)
                keep(context, Part.UBUNTU, container)
            }
            if (part == Part.WINDOWS) {
                Containers.start(context, container.name)
                progress.step("packages")
                sendTools(context, container, TOOLS)
                script(context, container, "windows", mapOf("PC_STORAGE" to container.home), stopper, progress::take)
                keep(context, Part.WINDOWS, container)
                runCatching { Windows.tellSystem(context, container) }
            }
            if (part == Part.MAC) {
                Containers.start(context, container.name)
                progress.step("packages")
                sendTools(context, container, MAC_TOOLS)
                script(context, container, "mac", stopper = stopper, onLine = progress::take)
                keep(context, Part.MAC, container)
            }
        }
        val failure = result.exceptionOrNull()
        if (failure != null) Log.w(TAG, "turning on $part: $failure")
        show(part, when {
            failure == null -> if (AddOn.of(part) != null) State.Restart(isOn = true) else State.On
            stopper.isStopped -> State.Off
            // Whatever failed, a full disk is the reason that helps.
            else -> State.Failed(if (freeMegabytes() < 100) "space" else reasonOf(failure))
        })
        look(context)
    }

    fun stop() = stopper.stop()

    private fun sendTools(context: Context, container: Container, tools: Map<String, String>) {
        Containers.run(container.name, listOf("mkdir", "-p", "/usr/local/lib/barq"), isRoot = true) {}
        // The two .tar.xz are only there when mended/build.sh and mended/mac/build.sh ran before the app was built.
        val there = context.assets.list("").orEmpty()
        for ((name, asset) in tools.filterValues { it in there }) {
            Containers.put(container.name, "/usr/local/lib/barq/$name", context.assets.open(asset).use { it.readBytes() })
        }
    }

    /** Deletes the container with everything in it. The person's files are not in it. */
    suspend fun remove(context: Context) = withContext(Dispatchers.IO) {
        listOf(Part.UBUNTU, Part.WINDOWS, Part.MAC).forEach { show(it, State.Looking) }
        runCatching { container()?.let { Containers.delete(it.name) } }.onFailure { Log.w(TAG, "delete: $it") }
        preferences(context).edit().remove("finished").apply()
        look(context)
    }

    private fun makeContainer(context: Context, progress: Progress): Container {
        progress.step("download")
        progress.begin("image")
        val image = Image.find(Network.read(Image.INDEX, stopper), "ubuntu", RELEASE) ?: throw SetupFailure("offline")
        val sum = Image.sumOf(Network.read(image.sums, stopper)) ?: throw SetupFailure("damaged")
        val file = File(context.cacheDir, "ubuntu.tar.xz")
        try {
            if (Network.download(image.rootfs, file, stopper) { progress.take(Line.Loaded(it)) } != sum) throw SetupFailure("damaged")
            progress.step("unpack")
            progress.begin("unpack")
            return unpack(context, file) { progress.take(Line.Worked(it)) }
        } finally {
            file.delete()
        }
    }

    private fun unpack(context: Context, file: File, onPart: (Float) -> Unit): Container {
        val taken = Containers.list().map { it.name }
        val person = Names.accountOf(context.getSystemService(UserManager::class.java)?.userName)
        val (read, write) = ParcelFileDescriptor.createPipe()
        val tar = SeekableXZInputStream(SeekableFileInputStream(file))
        val feeder = Thread {
            // The service stops reading when something is wrong, and says so itself.
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(write).use { out -> tar.use { it.copyTo(out, 64 * 1024) } } }
        }.apply { start() }
        return read.use {
            Containers.create(if (NAME in taken) FALLBACK_NAME else NAME, "ubuntu", RELEASE, person, it.fileDescriptor) { bytes ->
                onPart((bytes.toFloat() / tar.length()).coerceIn(0f, 1f))
                if (stopper.isStopped) read.close()
            }
        }.also { feeder.join() }
    }

    /** The service answers when all is installed, and says nothing until then. Its log does. */
    private fun provision(context: Context, container: Container, progress: Progress) {
        val watcher = Containers.Stopper()
        val watching = Thread {
            Thread.sleep(WATCH_AFTER_MS)
            val words = listOf("sh", "-c", asset(context, "watch.sh"))
            runCatching { Containers.run(container.name, words, isRoot = true, stopper = watcher) { text -> Line.of(text)?.let(progress::take) } }
        }.apply { start() }
        try {
            Containers.provision(context, container.name)
        } finally {
            watcher.stop()
            watching.join()
        }
    }

    /** What the script [name] of assets/ does, one after the other. */
    fun sharesOf(context: Context, name: String): List<Share> = Shares.of(asset(context, "$name.sh"))

    /** Runs a script of assets/ as the container's root; throws what it says went wrong. Blocks. */
    fun script(context: Context, container: Container, name: String, values: Map<String, String> = emptyMap(), stopper: Containers.Stopper = Containers.Stopper(), onLine: (Line) -> Unit) {
        var isDone = false
        var failure: String? = null
        Containers.run(container.name, listOf("sh", "-c", asset(context, "common.sh") + asset(context, "$name.sh")), values, isRoot = true, stopper) { text ->
            when (val line = Line.of(text)) {
                is Line.Failed -> failure = line.reason
                Line.Done -> isDone = true
                null -> {}
                else -> onLine(line)
            }
        }
        failure?.let { throw SetupFailure(it) }
        if (!isDone) throw SetupFailure("stopped")
    }

    private fun asset(context: Context, name: String) = context.assets.open(name).use { it.readBytes().decodeToString() }

    private fun freeMegabytes() = StatFs(Environment.getDataDirectory().path).availableBytes shr 20

    private fun reasonOf(failure: Throwable) = when (failure) {
        is SetupFailure -> failure.reason
        is Refused -> when (failure.code) {
            "no_space" -> "space"
            "provision_offline" -> "offline"
            "bad_archive" -> "damaged"
            else -> "service"
        }
        else -> "service"
    }
}
