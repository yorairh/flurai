package com.flurai.app.core.story

import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** A download that failed, with a message for the learner. Nothing of it is left on the phone. */
class StoryMediaException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A story's media zip as it arrives: its bytes and their [length] (-1 when unknown). */
class MediaDownload(val stream: InputStream, val length: Long)

/** Where story media zips come from: the `stories-media` GitHub release in the app, a map in tests. */
fun interface StoryMediaSource {
    /** Opens [story]'s zip; throws IOException when it cannot be reached, [StoryMediaException] when it is not there. */
    fun open(story: Story): MediaDownload
}

/**
 * The pictures and narration of the stories, downloaded on demand: one folder per story under [root]
 * (root/0087/02.jpg). A story is downloaded when its folder holds a marker with the story's [Story.mediaSha256], so a
 * content update that changes a story's media makes it "not downloaded" again. A download goes to temporary files
 * and replaces the folder only when the zip has the right size and hash and holds exactly the story's files; any
 * failure deletes the temporary files and leaves an earlier download as it was.
 */
class StoryMediaStore(private val root: File, private val source: StoryMediaSource) {
    fun folder(story: Story): File = File(root, story.folder)

    fun file(story: Story, name: String): File = File(folder(story), name)

    fun isDownloaded(story: Story): Boolean {
        val marker = File(folder(story), MARKER)
        return marker.isFile && marker.readText().trim() == story.mediaSha256
    }

    /** Downloads [story]'s media (blocking; call it off the main thread), reporting progress from 0 to 1. */
    fun download(story: Story, onProgress: (Float) -> Unit = {}) {
        root.mkdirs()
        val part = File(root, "${story.folder}.part")
        val unpacked = File(root, "${story.folder}.tmp")
        try {
            val sha256 = fetch(story, part, onProgress)
            if (part.length() != story.mediaSize || sha256 != story.mediaSha256) {
                throw StoryMediaException("The download was damaged. Try again.")
            }
            unpack(story, part, unpacked)
            val target = folder(story)
            target.deleteRecursively()
            if (!unpacked.renameTo(target)) {
                unpacked.copyRecursively(target, overwrite = true)
            }
            // Last, so a folder without it (an interrupted copy) never counts as downloaded.
            File(target, MARKER).writeText(story.mediaSha256)
            onProgress(1f)
        } catch (e: StoryMediaException) {
            throw e
        } catch (e: IOException) {
            throw StoryMediaException(CONNECTION_PROBLEM, e)
        } finally {
            part.delete()
            unpacked.deleteRecursively()
        }
    }

    fun delete(story: Story) {
        folder(story).deleteRecursively()
    }

    /** Streams the zip into [part]; returns its SHA-256 in hex. */
    private fun fetch(story: Story, part: File, onProgress: (Float) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val download = source.open(story)
        val total = (if (download.length > 0) download.length else story.mediaSize).coerceAtLeast(1)
        var read = 0L
        download.stream.use { input ->
            part.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    read += n
                    onProgress((read.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Unzips [zip] into [into], accepting only the story's own files (plain names, so nothing lands elsewhere). */
    private fun unpack(story: Story, zip: File, into: File) {
        into.deleteRecursively()
        into.mkdirs()
        val expected = story.mediaFiles
        ZipInputStream(zip.inputStream()).use { input ->
            generateSequence { input.nextEntry }.forEach { entry ->
                if (entry.isDirectory || entry.name !in expected) {
                    throw StoryMediaException("The download held a file it should not have (${entry.name}).")
                }
                File(into, entry.name).outputStream().use { input.copyTo(it) }
            }
        }
        val missing = expected.filterNot { File(into, it).isFile }.sorted()
        if (missing.isNotEmpty()) throw StoryMediaException("The download is missing ${missing.joinToString()}.")
    }

    companion object {
        const val MARKER = ".sha256"
        const val CONNECTION_PROBLEM = "Couldn't download the story. Check your connection and try again."
        private const val BUFFER = 64 * 1024
    }
}

/** Story media from the permanent `stories-media` pre-release of the FluRai repository (one NNNN.zip per story). */
class GitHubStoryMedia(private val base: String = BASE) : StoryMediaSource {
    override fun open(story: Story): MediaDownload {
        val connection = URL("$base/${story.folder}.zip").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", "FluRai (personal Japanese study app)")
        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            connection.disconnect()
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw StoryMediaException("This story isn't available to download yet.")
            }
            throw IOException("HTTP $code")
        }
        val stream = object : FilterInputStream(connection.inputStream) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    connection.disconnect()
                }
            }
        }
        return MediaDownload(stream, connection.contentLengthLong)
    }

    companion object {
        const val BASE = "https://github.com/yorairh/flurai/releases/download/stories-media"
    }
}
