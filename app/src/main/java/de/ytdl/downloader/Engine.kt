package de.ytdl.downloader

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.io.IOException

data class Job(
    val url: String,
    val video: Boolean,
    val height: Int,      // 0 = beste Qualität
    val audio: String,    // mp3 | m4a | opus
    val playlist: Boolean,
)

/** Kapselt yt-dlp (youtubedl-android): Initialisierung, Optionen, Export in "Downloads". */
object Engine {
    const val TARGET_FOLDER = "YT-Downloader"

    @Volatile
    private var initialized = false

    @Volatile
    private var updated = false

    private val ansi = Regex("\u001B\\[[0-9;]*[A-Za-z]")

    fun clean(text: String?): String = ansi.replace(text ?: "", "").trim()

    @Synchronized
    fun ensureInit(ctx: Context) {
        if (initialized) return
        YoutubeDL.init(ctx)
        FFmpeg.init(ctx)
        initialized = true
    }

    /** Lädt einmal pro App-Start die neueste yt-dlp-Version (YouTube ändert sich ständig). */
    fun updateOnce(ctx: Context, log: (String) -> Unit) {
        if (updated) return
        update(ctx, log)
    }

    fun update(ctx: Context, log: (String) -> Unit) {
        try {
            log("Prüfe auf yt-dlp-Update…")
            val status = YoutubeDL.updateYoutubeDL(ctx)
            log("yt-dlp: ${status?.name ?: "unbekannt"} (Version ${YoutubeDL.version(ctx) ?: "?"})")
            updated = true
        } catch (e: Exception) {
            log("Update nicht möglich: ${clean(e.message)}")
        }
    }

    fun buildRequest(ctx: Context, job: Job, outDir: File, log: (String) -> Unit): YoutubeDLRequest {
        val request = YoutubeDLRequest(job.url)

        val template = if (job.playlist) {
            "%(playlist_title)s/%(playlist_index)s - %(title)s.%(ext)s"
        } else {
            "%(title)s.%(ext)s"
        }
        request.addOption("-o", File(outDir, template).absolutePath)
        request.addOption("--newline")
        request.addOption("--no-cache-dir")
        request.addOption("--windows-filenames")
        if (!job.playlist) request.addOption("--no-playlist")

        if (job.video) {
            val h = if (job.height > 0) "[height<=${job.height}]" else ""
            request.addOption("-f", "bv*$h+ba/b$h")
            // H.264/AAC bevorzugen: läuft auf jedem Handy ohne Codec-Probleme
            request.addOption("-S", "vcodec:h264,res,acodec:m4a")
            request.addOption("--merge-output-format", "mp4")
        } else {
            request.addOption("-f", "bestaudio/best")
            request.addOption("-x")
            request.addOption("--audio-format", job.audio)
            request.addOption("--audio-quality", "192K")
        }

        // JavaScript-Laufzeit für YouTube (QuickJS wird beim Bauen als libqjs.so mitgeliefert)
        val qjs = File(ctx.applicationInfo.nativeLibraryDir, "libqjs.so")
        if (qjs.exists()) {
            request.addOption("--js-runtimes", "quickjs:" + qjs.absolutePath)
            request.addOption("--remote-components", "ejs:github")
        } else {
            log("Hinweis: libqjs.so fehlt in der App – YouTube-Downloads schlagen dann oft fehl.")
        }
        return request
    }

    /** Verschiebt fertige Dateien nach Downloads/YT-Downloader. Gibt die Anzahl zurück. */
    fun exportToDownloads(ctx: Context, dir: File): Int {
        val resolver = ctx.contentResolver
        var count = 0
        val files = dir.walkTopDown().filter {
            it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") &&
                !it.name.endsWith(".temp")
        }
        for (file in files) {
            val sub = file.parentFile?.relativeTo(dir)?.path.orEmpty()
            var relative = Environment.DIRECTORY_DOWNLOADS + "/" + TARGET_FOLDER
            if (sub.isNotEmpty()) relative += "/$sub"

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(file.extension))
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Konnte ${file.name} nicht in Downloads anlegen.")
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("Konnte ${file.name} nicht schreiben.")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            count++
        }
        return count
    }

    private fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        else -> "application/octet-stream"
    }
}
