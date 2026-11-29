package de.ytdl.downloader

import android.os.Handler
import android.os.Looper

/**
 * Gemeinsamer Zustand zwischen Download-Service (Hintergrund-Thread) und Oberfläche.
 * Die Oberfläche trägt sich als [listener] ein und liest die Felder auf dem Main-Thread.
 */
object DownloadState {
    private val main = Handler(Looper.getMainLooper())
    private val logBuf = StringBuilder()

    @Volatile
    var running = false
        private set

    @Volatile
    var progress = 0
        private set

    @Volatile
    var status = "Bereit."
        private set

    @Volatile
    var listener: (() -> Unit)? = null

    fun logText(): String = synchronized(logBuf) { logBuf.toString() }

    fun begin() {
        running = true
        progress = 0
        status = "Starte…"
        notifyUi()
    }

    fun update(progress: Int = this.progress, status: String = this.status) {
        this.progress = progress
        this.status = status
        notifyUi()
    }

    fun finish(status: String) {
        running = false
        this.status = status
        notifyUi()
    }

    fun log(line: String) {
        synchronized(logBuf) {
            logBuf.append(line).append('\n')
            // Protokoll begrenzen
            if (logBuf.length > 20000) logBuf.delete(0, logBuf.length - 15000)
        }
        notifyUi()
    }

    private fun notifyUi() {
        main.post { listener?.invoke() }
    }
}
