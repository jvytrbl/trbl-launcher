package de.mm20.launcher2.ui.launcher.homepages

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Keeps the app pages and the dock in a file on the phone. Changes are saved right away. */
object HomeLayoutStore {
    internal const val FILE_NAME = "home_layout.json"
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private var file: File? = null
    private val _layout = MutableStateFlow<HomeLayout?>(null)

    /** Null until it has been read */
    val layout: StateFlow<HomeLayout?> = _layout.asStateFlow()

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, FILE_NAME)
        file = f
        scope.launch {
            mutex.withLock {
                _layout.value = (read(f) ?: HomeLayout()).withGridSize()
            }
        }
    }

    /** Changes the layout once it has been read. Does nothing before. */
    fun update(transform: (HomeLayout) -> HomeLayout) {
        scope.launch {
            mutex.withLock {
                val current = _layout.value ?: return@withLock
                val next = transform(current)
                if (next == current) return@withLock
                _layout.value = next
                file?.let {
                    try {
                        HomeLayoutHistory.keep(it.parentFile!!, it, current, next)
                    } catch (e: IOException) {
                        Log.e("HomeLayout", "No copy of the home pages could be kept", e)
                    }
                    write(it, next)
                }
            }
        }
    }

    /** The home pages from before, newest first */
    internal suspend fun earlier(): List<HomeLayoutHistory.Entry> = withContext(Dispatchers.IO) {
        val dir = file?.parentFile ?: return@withContext emptyList()
        HomeLayoutHistory.list(dir, ::read)
    }

    /** Goes back to [entry]. The pages of now are kept as earlier ones, and new apps come to the end again. */
    internal fun goBackTo(entry: HomeLayoutHistory.Entry) = update { entry.layout.withGridSize() }

    private fun read(f: File): HomeLayout? {
        if (!f.exists()) return null
        return try {
            json.decodeFromString<HomeLayout>(f.readText())
        } catch (e: SerializationException) {
            Log.e("HomeLayout", "Saved home layout could not be read", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.e("HomeLayout", "Saved home layout could not be read", e)
            null
        } catch (e: IOException) {
            Log.e("HomeLayout", "Saved home layout could not be read", e)
            null
        }
    }

    private fun write(f: File, layout: HomeLayout) {
        val temp = File(f.path + ".tmp")
        try {
            temp.writeText(json.encodeToString(HomeLayout.serializer(), layout))
            if (!temp.renameTo(f)) throw IOException("Home layout could not be saved")
        } catch (e: IOException) {
            Log.e("HomeLayout", "Home layout could not be saved", e)
            temp.delete()
        }
    }
}
