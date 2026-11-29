package de.ytdl.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File

/**
 * Läuft als Vordergrund-Service, damit Android den Download nicht beendet,
 * sobald die App in den Hintergrund geht.
 */
class DownloadService : Service() {

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var processId: String? = null

    @Volatile
    private var cancelled = false

    private var lastNotifiedProgress = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> cancel()

            ACTION_START, ACTION_UPDATE -> {
                // Muss sofort passieren, sonst beendet Android den Service.
                startForeground(
                    NOTIF_ID,
                    buildNotification("Starte…", 0, true),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
                if (worker?.isAlive == true) return START_NOT_STICKY

                val job = if (intent!!.action == ACTION_START) readJob(intent) else null
                cancelled = false
                lastNotifiedProgress = -1
                DownloadState.begin()
                val t = Thread { runWork(job) }
                worker = t
                t.start()
            }

            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun readJob(intent: Intent) = Job(
        url = intent.getStringExtra(EXTRA_URL).orEmpty(),
        video = intent.getBooleanExtra(EXTRA_VIDEO, true),
        height = intent.getIntExtra(EXTRA_HEIGHT, 0),
        audio = intent.getStringExtra(EXTRA_AUDIO) ?: "mp3",
        playlist = intent.getBooleanExtra(EXTRA_PLAYLIST, false),
    )

    private fun cancel() {
        cancelled = true
        DownloadState.update(status = "Breche ab…")
        processId?.let { YoutubeDL.destroyProcessById(it) }
    }

    // ------------------------------------------------------------------ Arbeit
    private fun runWork(job: Job?) {
        val ctx = applicationContext
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytdl:download")
        wakeLock.acquire(2 * 60 * 60 * 1000L)

        val tmp = File(getExternalFilesDir(null) ?: filesDir, "tmp-" + System.currentTimeMillis())
        var finalStatus = "Fertig."
        try {
            DownloadState.update(status = "Initialisiere…")
            Engine.ensureInit(ctx)

            if (job == null) {
                Engine.update(ctx) { DownloadState.log(it) }
                finalStatus = "Aktualisierung abgeschlossen."
            } else {
                Engine.updateOnce(ctx) { DownloadState.log(it) }
                tmp.mkdirs()
                DownloadState.update(status = "Lade Informationen…")
                DownloadState.log("Starte: ${job.url}")

                val request = Engine.buildRequest(ctx, job, tmp) { DownloadState.log(it) }
                val pid = "dl-" + System.currentTimeMillis()
                processId = pid

                YoutubeDL.execute(request, pid) { progress, eta, line ->
                    onLine(progress, eta, line)
                }

                DownloadState.update(progress = 100, status = "Speichere in Downloads…")
                val count = Engine.exportToDownloads(ctx, tmp)
                if (count == 0) throw IllegalStateException("Es wurde keine Datei erzeugt.")
                finalStatus = "Fertig: $count Datei(en) in Downloads/${Engine.TARGET_FOLDER}"
            }
        } catch (e: Exception) {
            if (cancelled) {
                finalStatus = "Abgebrochen."
            } else {
                val msg = Engine.clean(e.message)
                DownloadState.log("Fehler: $msg")
                finalStatus = "Fehler: " + hint(msg)
            }
        } finally {
            processId = null
            tmp.deleteRecursively()
            if (wakeLock.isHeld) wakeLock.release()
        }

        DownloadState.finish(finalStatus)
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).notify(
            DONE_ID,
            NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("YT Downloader")
                .setContentText(finalStatus)
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build(),
        )
        stopSelf()
    }

    private fun onLine(progress: Float, eta: Long, line: String) {
        if (PROGRESS_LINE.containsMatchIn(line)) {
            val p = progress.toInt().coerceIn(0, 100)
            val etaText = if (eta > 0) " · noch ${eta} s" else ""
            val text = "Lade herunter… $p %$etaText"
            DownloadState.update(progress = p, status = text)
            if (p != lastNotifiedProgress) {
                lastNotifiedProgress = p
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIF_ID, buildNotification(text, p, false))
            }
        } else if (line.isNotBlank()) {
            DownloadState.log(Engine.clean(line))
            if (line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]")) {
                DownloadState.update(status = "Verarbeite Datei…")
            }
        }
    }

    private fun hint(msg: String): String = when {
        "Sign in to confirm" in msg ->
            "YouTube verlangt eine Bot-Prüfung. Später erneut versuchen oder yt-dlp aktualisieren."
        "JavaScript runtime" in msg || "Requested format is not available" in msg ->
            "YouTube-Formate nicht lesbar (JavaScript-Laufzeit?). Siehe Protokoll."
        "Unable to download" in msg || "Temporary failure" in msg || "timed out" in msg ->
            "Netzwerkproblem. Verbindung prüfen."
        else -> "Download fehlgeschlagen (Details im Protokoll)."
    }

    // ------------------------------------------------------------ Benachrichtigung
    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean): Notification {
        val cancelIntent = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("YT Downloader")
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(0, "Abbrechen", cancelIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "de.ytdl.downloader.START"
        const val ACTION_UPDATE = "de.ytdl.downloader.UPDATE"
        const val ACTION_CANCEL = "de.ytdl.downloader.CANCEL"

        const val EXTRA_URL = "url"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_PLAYLIST = "playlist"

        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 1
        private const val DONE_ID = 2

        private val PROGRESS_LINE = Regex("""^\[download\]\s+\d+(\.\d+)?%""")
    }
}
