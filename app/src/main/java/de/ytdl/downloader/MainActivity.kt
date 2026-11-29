package de.ytdl.downloader

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private val qualityLabels = listOf("Beste", "1080p", "720p", "480p", "360p")
    private val qualityHeights = listOf(0, 1080, 720, 480, 360)
    private val audioFormats = listOf("mp3", "m4a", "opus")

    private lateinit var urlInput: TextInputEditText
    private lateinit var modeGroup: RadioGroup
    private lateinit var optionLabel: TextView
    private lateinit var qualitySpinner: Spinner
    private lateinit var audioSpinner: Spinner
    private lateinit var playlistCheck: CheckBox
    private lateinit var startButton: MaterialButton
    private lateinit var cancelButton: MaterialButton
    private lateinit var updateButton: MaterialButton
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var logText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        modeGroup = findViewById(R.id.modeGroup)
        optionLabel = findViewById(R.id.optionLabel)
        qualitySpinner = findViewById(R.id.qualitySpinner)
        audioSpinner = findViewById(R.id.audioSpinner)
        playlistCheck = findViewById(R.id.playlistCheck)
        startButton = findViewById(R.id.startButton)
        cancelButton = findViewById(R.id.cancelButton)
        updateButton = findViewById(R.id.updateButton)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)
        logText = findViewById(R.id.logText)

        qualitySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, qualityLabels)
        audioSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, audioFormats)

        modeGroup.setOnCheckedChangeListener { _, _ -> updateModeViews() }
        findViewById<MaterialButton>(R.id.pasteButton).setOnClickListener { pasteFromClipboard() }
        startButton.setOnClickListener { startDownload() }
        cancelButton.setOnClickListener { sendToService(DownloadService.ACTION_CANCEL, foreground = false) }
        updateButton.setOnClickListener { startUpdate() }

        updateModeViews()
        handleShareIntent(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        DownloadState.listener = { render() }
        render()
    }

    override fun onStop() {
        super.onStop()
        DownloadState.listener = null
    }

    // ------------------------------------------------------------------ UI
    private fun updateModeViews() {
        val video = modeGroup.checkedRadioButtonId == R.id.modeVideo
        optionLabel.text = if (video) "Qualität:" else "Format:"
        qualitySpinner.visibility = if (video) View.VISIBLE else View.GONE
        audioSpinner.visibility = if (video) View.GONE else View.VISIBLE
    }

    private fun render() {
        val running = DownloadState.running
        startButton.isEnabled = !running
        updateButton.isEnabled = !running
        cancelButton.isEnabled = running
        progressBar.isIndeterminate = running && DownloadState.progress <= 0
        progressBar.progress = DownloadState.progress
        statusText.text = DownloadState.status
        val log = DownloadState.logText()
        if (logText.text.toString() != log) logText.text = log
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val url = extractUrl(text)
        if (url != null) urlInput.setText(url)
        else Toast.makeText(this, "Kein Link in der Zwischenablage.", Toast.LENGTH_SHORT).show()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val url = extractUrl(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
            if (url != null) urlInput.setText(url)
        }
    }

    private fun extractUrl(text: String): String? =
        Regex("https?://\\S+").find(text)?.value

    // ------------------------------------------------------------ Aktionen
    private fun startDownload() {
        if (DownloadState.running) return
        val url = extractUrl(urlInput.text?.toString().orEmpty())
        if (url == null) {
            Toast.makeText(this, "Bitte einen gültigen Link eingeben.", Toast.LENGTH_SHORT).show()
            return
        }
        val video = modeGroup.checkedRadioButtonId == R.id.modeVideo
        sendToService(DownloadService.ACTION_START, foreground = true) {
            putExtra(DownloadService.EXTRA_URL, url)
            putExtra(DownloadService.EXTRA_VIDEO, video)
            putExtra(DownloadService.EXTRA_HEIGHT, qualityHeights[qualitySpinner.selectedItemPosition])
            putExtra(DownloadService.EXTRA_AUDIO, audioFormats[audioSpinner.selectedItemPosition])
            putExtra(DownloadService.EXTRA_PLAYLIST, playlistCheck.isChecked)
        }
    }

    private fun startUpdate() {
        if (DownloadState.running) return
        sendToService(DownloadService.ACTION_UPDATE, foreground = true)
    }

    private fun sendToService(
        action: String,
        foreground: Boolean,
        extras: (Intent.() -> Unit)? = null,
    ) {
        val intent = Intent(this, DownloadService::class.java).setAction(action)
        extras?.invoke(intent)
        try {
            if (foreground) ContextCompat.startForegroundService(this, intent)
            else startService(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Konnte nicht starten: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
