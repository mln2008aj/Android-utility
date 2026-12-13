package com.commandcentre.app.system

import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import com.commandcentre.app.Actions
import com.commandcentre.app.data.Prefs
import com.commandcentre.app.data.Store
import com.commandcentre.app.util.TimeUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Screen recorder → Movies/CommandCentre/Screen_yyyyMMdd_HHmmss.mp4 */
class RecorderService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var display: VirtualDisplay? = null
    private var pfd: ParcelFileDescriptor? = null
    private var outUri: Uri? = null
    private var outFile: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            Actions.RECORDER_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, 0)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_DATA)
                goForeground()
                if (data == null || !start(code, data)) {
                    Toast.makeText(this, "Could not start recording", Toast.LENGTH_SHORT).show()
                    stopSelf()
                }
            }
            Actions.RECORDER_STOP -> {
                stopRecording()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val stop = PendingIntent.getService(
            this, 7030, Intent(this, RecorderService::class.java).setAction(Actions.RECORDER_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notifier.service(
            this, "Recording screen", "Tap Stop to finish and save",
            Notifier.openApp(this, Actions.OPEN_RECORDER, 7031), stop,
        )
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.RECORDER_NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(Notifier.RECORDER_NOTIF_ID, n)
        }
    }

    private fun start(code: Int, data: Intent): Boolean = try {
        val metrics = resources.displayMetrics
        var w = metrics.widthPixels
        var h = metrics.heightPixels
        val scale = minOf(1f, 1920f / maxOf(w, h))
        w = ((w * scale).toInt() / 2) * 2
        h = ((h * scale).toInt() / 2) * 2
        val dpi = metrics.densityDpi

        val name = "Screen_${TimeUtil.dateFile()}.mp4"
        val fd = openOutput(name) ?: throw IllegalStateException("No output")

        val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        val mic = Prefs.recordMic && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (mic) mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setOutputFile(fd)
        mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if (mic) {
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(128_000)
            mr.setAudioSamplingRate(44_100)
        }
        mr.setVideoSize(w, h)
        mr.setVideoFrameRate(30)
        mr.setVideoEncodingBitRate(6_000_000)
        mr.prepare()

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data) ?: throw IllegalStateException("No projection")
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopRecording()
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))
        display = proj.createVirtualDisplay(
            "CommandCentreRecorder", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mr.surface, null, null,
        )
        mr.start()
        recorder = mr
        projection = proj
        _recording.value = System.currentTimeMillis()
        true
    } catch (e: Exception) {
        cleanup(deleteOutput = true)
        false
    }

    private fun openOutput(name: String): java.io.FileDescriptor? {
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CommandCentre")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            outUri = uri
            pfd = contentResolver.openFileDescriptor(uri, "w")
            pfd?.fileDescriptor
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CommandCentre")
            dir.mkdirs()
            val f = File(dir, name)
            outFile = f
            pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE)
            pfd?.fileDescriptor
        }
    }

    private fun stopRecording() {
        if (recorder == null) return
        var ok = true
        try { recorder?.stop() } catch (e: Exception) { ok = false }
        cleanup(deleteOutput = !ok)
        if (ok) {
            val where = outUri?.toString() ?: outFile?.absolutePath ?: ""
            Prefs.lastRecording = where
            Store.addLog("Screen recording saved to Movies/CommandCentre")
            Toast.makeText(this, "Saved to Movies/CommandCentre", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cleanup(deleteOutput: Boolean) {
        try { recorder?.release() } catch (e: Exception) { }
        try { display?.release() } catch (e: Exception) { }
        try { projection?.stop() } catch (e: Exception) { }
        try { pfd?.close() } catch (e: Exception) { }
        recorder = null
        display = null
        projection = null
        pfd = null
        val uri = outUri
        if (uri != null && Build.VERSION.SDK_INT >= 29) {
            try {
                if (deleteOutput) contentResolver.delete(uri, null, null)
                else contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { }
        } else if (deleteOutput) {
            outFile?.delete()
        }
        _recording.value = 0L
    }

    override fun onDestroy() {
        stopRecording()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"

        /** 0 when idle, otherwise the start time. */
        private val _recording = MutableStateFlow(0L)
        val recording: StateFlow<Long> = _recording.asStateFlow()

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, RecorderService::class.java).setAction(Actions.RECORDER_START)
                .putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)
            androidx.core.content.ContextCompat.startForegroundService(ctx, i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, RecorderService::class.java).setAction(Actions.RECORDER_STOP))
        }
    }
}
