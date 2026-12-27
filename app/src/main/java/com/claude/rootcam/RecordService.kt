package com.claude.rootcam

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.os.*
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class RecordService : Service() {

    companion object {
        const val CHANNEL_ID = "rootcam_rec"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.claude.rootcam.STOP"
    }

    private lateinit var bgThread: HandlerThread
    private lateinit var bgHandler: Handler
    private val mainHandler = Handler(Looper.getMainLooper())

    private var cameraDevice: CameraDevice? = null
    private var currentCameraId: String? = null
    private var session: CameraCaptureSession? = null
    private var recorder: MediaRecorder? = null
    private var rotating = false

    private val rotateRunnable = object : Runnable {
        override fun run() {
            rotateSegment()
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        bgThread = HandlerThread("rootcam-cam")
        bgThread.start()
        bgHandler = Handler(bgThread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground()
        Store.running = true
        Silence.apply(this)
        openCameraAndStart()
        return START_STICKY
    }

    private fun startForeground() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Grabación de seguridad", NotificationManager.IMPORTANCE_LOW)
            mgr.createNotificationChannel(ch)
        }
        val stopIntent = Intent(this, RecordService::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("RootCam grabando")
            .setContentText("Cámara de seguridad activa")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .addAction(0, "Detener", stopPi)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun openCameraAndStart() {
        try {
            val mgr = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val wantFront = Store.facing == "front"
            var chosen: String? = null
            for (id in mgr.cameraIdList) {
                val ch = mgr.getCameraCharacteristics(id)
                val lens = ch.get(CameraCharacteristics.LENS_FACING)
                if (wantFront && lens == CameraCharacteristics.LENS_FACING_FRONT) { chosen = id; break }
                if (!wantFront && lens == CameraCharacteristics.LENS_FACING_BACK) { chosen = id; break }
            }
            if (chosen == null) chosen = mgr.cameraIdList.firstOrNull()
            if (chosen == null) { fail("No se encontró ninguna cámara"); return }

            mgr.openCamera(chosen, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    currentCameraId = chosen
                    startRecordingSession(device, chosen)
                }
                override fun onDisconnected(device: CameraDevice) {
                    device.close(); cameraDevice = null
                }
                override fun onError(device: CameraDevice, error: Int) {
                    device.close(); cameraDevice = null
                    fail("Error al abrir la cámara (código $error)")
                }
            }, bgHandler)
        } catch (e: SecurityException) {
            fail("Falta el permiso de cámara o micrófono")
        } catch (e: Exception) {
            fail("Error al iniciar: ${e.message}")
        }
    }

    private fun pickSize(mgr: CameraManager, cameraId: String): android.util.Size {
        val ch = mgr.getCameraCharacteristics(cameraId)
        val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) as StreamConfigurationMap
        val sizes = map.getOutputSizes(MediaRecorder::class.java)?.toList() ?: emptyList()
        val target = when (Store.quality) {
            "480" -> android.util.Size(720, 480)
            "1080" -> android.util.Size(1920, 1080)
            else -> android.util.Size(1280, 720)
        }
        if (sizes.isEmpty()) return target
        return sizes.minByOrNull {
            kotlin.math.abs(it.width.toLong() * it.height - target.width.toLong() * target.height)
        } ?: sizes[0]
    }

    private fun bitrateFor(q: String) = when (q) {
        "480" -> 1_500_000
        "1080" -> 8_000_000
        else -> 4_000_000
    }

    private fun newFile(): File {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return File(Store.dir(this), "rec_${fmt.format(Date())}.mp4")
    }

    private fun buildRecorder(size: android.util.Size): MediaRecorder {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        val withAudio = Store.audio
        if (withAudio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        if (withAudio) r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setVideoSize(size.width, size.height)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(bitrateFor(Store.quality))
        r.setOutputFile(newFile().absolutePath)
        r.prepare()
        return r
    }

    private fun startRecordingSession(device: CameraDevice, cameraId: String) {
        try {
            val mgr = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val size = pickSize(mgr, cameraId)
            val rec = buildRecorder(size)
            recorder = rec
            val surface = rec.surface

            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        session = s
                        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                        req.addTarget(surface)
                        req.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                        try {
                            s.setRepeatingRequest(req.build(), null, bgHandler)
                            rec.start()
                            mainHandler.postDelayed(rotateRunnable, Store.segmentMinutes * 60_000L)
                        } catch (e: Exception) {
                            fail("No se pudo iniciar la grabación: ${e.message}")
                        }
                    }
                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        fail("No se pudo configurar la sesión de cámara")
                    }
                },
                bgHandler
            )
        } catch (e: Exception) {
            fail("Error preparando la grabación: ${e.message}")
        }
    }

    private fun rotateSegment() {
        if (rotating) return
        rotating = true
        try {
            session?.stopRepeating()
            session?.close()
            session = null
            try { recorder?.stop() } catch (_: Exception) {}
            recorder?.release()
            recorder = null
            Store.enforceStorageLimit(this)
            val dev = cameraDevice
            val id = currentCameraId
            if (dev != null && id != null) startRecordingSession(dev, id)
        } catch (e: Exception) {
            fail("Error al rotar el clip: ${e.message}")
        } finally {
            rotating = false
        }
    }

    private fun fail(msg: String) {
        Store.lastError = msg
        Store.running = false
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(rotateRunnable)
        try {
            session?.stopRepeating()
            session?.close()
        } catch (_: Exception) {}
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        try { cameraDevice?.close() } catch (_: Exception) {}
        session = null
        recorder = null
        cameraDevice = null
        Store.running = false
        Silence.restore(this)
        bgThread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
