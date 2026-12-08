package com.flurai.app.core.story

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the published story catalog comes from: its text, or an exception when it cannot be fetched. */
fun interface StoryCatalogSource {
    fun fetch(): String
}

/**
 * The stories the app lists: the catalog published on the `media` release of yorairh/flurai-stories ([source]). The
 * app carries no story, so every story, including those added after the app was built, comes from there. The catalog
 * is kept in [folder] (catalog.json, with the time it was fetched), so it works offline once fetched; [refresh] fetches
 * it again at most once every [refreshMillis] (an hour; every time in preview builds, so a story being tested shows at
 * once). Stories that need an app newer than [versionCode] are left out ([listedStories]). No Android in here: the app
 * passes the folder, the source and the clock.
 */
class StoryCatalogStore(
    private val folder: File,
    private val source: StoryCatalogSource,
    private val versionCode: Int,
    private val now: () -> Long = System::currentTimeMillis,
    private val refreshMillis: Long = REFRESH_MILLIS,
) {
    private val mutex = Mutex()
    private var saved: StoryCatalog? = null
    private var loaded = false

    private val _stories = MutableStateFlow<List<Story>?>(null)

    /** The stories to list; null until [load] has read the saved catalog. */
    val stories: StateFlow<List<Story>?> = _stories

    private val catalogFile get() = File(folder, CATALOG)
    private val fetchedFile get() = File(folder, FETCHED)

    /** Reads the saved catalog (the first time only) and returns the stories to list. */
    suspend fun load(): List<Story> = mutex.withLock {
        if (!loaded) {
            withContext(Dispatchers.IO) {
                saved = runCatching { catalogFile.takeIf { it.isFile }?.readText() }.getOrNull()?.let(::parseCatalog)
            }
            loaded = true
            publish()
        }
        _stories.value.orEmpty()
    }

    /**
     * Fetches the published catalog when the last fetch is older than [refreshMillis] (or [force]), saves it and lists its
     * stories. Returns whether a new catalog was taken; a failed fetch or an unreadable catalog changes nothing.
     */
    suspend fun refresh(force: Boolean = false): Boolean {
        load()
        if (!force) {
            val last = withContext(Dispatchers.IO) { runCatching { fetchedFile.readText().trim().toLong() }.getOrNull() }
            if (last != null && now() - last in 0 until refreshMillis) return false
        }
        val text = withContext(Dispatchers.IO) { runCatching { source.fetch() }.getOrNull() } ?: return false
        val catalog = parseCatalog(text) ?: return false
        withContext(Dispatchers.IO) {
            folder.mkdirs()
            val part = File(folder, "$CATALOG.part")
            part.writeText(text)
            if (!part.renameTo(catalogFile)) {
                part.copyTo(catalogFile, overwrite = true)
                part.delete()
            }
            fetchedFile.writeText(now().toString())
        }
        mutex.withLock {
            saved = catalog
            publish()
        }
        return true
    }

    private fun publish() {
        _stories.value = listedStories(saved, versionCode)
    }

    companion object {
        const val CATALOG = "catalog.json"
        const val FETCHED = "catalog.fetched"
        const val REFRESH_MILLIS = 60 * 60 * 1000L
    }
}

/**
 * The catalog published on the `media` release of flurai-stories: stories.json, which every released app reads, or
 * stories-preview.json ([preview]: debug and test builds), where tools/content/publish_story.py puts a new story
 * until the user has tried it.
 */
class GitHubStoryCatalog(private val preview: Boolean, private val base: String = GitHubStoryMedia.BASE) : StoryCatalogSource {
    override fun fetch(): String {
        val name = if (preview) "stories-preview.json" else "stories.json"
        val connection = URL("$base/$name").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "FluRai (personal Japanese study app)")
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** The cover of [story], on the `media` release of flurai-stories (Coil caches it). */
fun coverModel(story: Story): String = "${GitHubStoryMedia.BASE}/${story.folder}.jpg"
