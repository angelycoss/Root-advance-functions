package com.claude.rootcam

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import java.io.File

object Store {
    private lateinit var p: SharedPreferences

    fun init(ctx: Context) {
        if (!::p.isInitialized) p = ctx.getSharedPreferences("rootcam", Context.MODE_PRIVATE)
    }

    // "480", "720" o "1080"
    var quality: String
        get() = p.getString("quality", "720") ?: "720"
        set(v) = p.edit().putString("quality", v).apply()

    var audio: Boolean
        get() = p.getBoolean("audio", true)
        set(v) = p.edit().putBoolean("audio", v).apply()

    // "back" o "front"
    var facing: String
        get() = p.getString("facing", "back") ?: "back"
        set(v) = p.edit().putString("facing", v).apply()

    var segmentMinutes: Int
        get() = p.getInt("segment_min", 5)
        set(v) = p.edit().putInt("segment_min", v.coerceIn(1, 60)).apply()

    var maxStorageGB: Float
        get() = p.getFloat("max_gb", 8f)
        set(v) = p.edit().putFloat("max_gb", v.coerceIn(1f, 500f)).apply()

    var autoStartOnBoot: Boolean
        get() = p.getBoolean("autostart", false)
        set(v) = p.edit().putBoolean("autostart", v).apply()

    var running: Boolean
        get() = p.getBoolean("running", false)
        set(v) = p.edit().putBoolean("running", v).apply()

    var lastError: String
        get() = p.getString("last_error", "") ?: ""
        set(v) = p.edit().putString("last_error", v).apply()

    var silentMode: Boolean
        get() = p.getBoolean("silent_mode", true)
        set(v) = p.edit().putBoolean("silent_mode", v).apply()

    var speedUpFactor: Int
        get() = p.getInt("speedup", 4)
        set(v) = p.edit().putInt("speedup", v).apply()

    // Carpeta pública pero oculta (empieza por punto) dentro del
    // almacenamiento del teléfono: no sale en la Galería, pero se ve
    // en "Mis archivos" si activas "mostrar archivos ocultos", y con
    // la nueva versión también desde el botón "Ver" de la app.
    private const val HIDDEN_FOLDER = ".rootcam"

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true

    fun dir(ctx: Context): File {
        if (hasAllFilesAccess()) {
            val base = File(Environment.getExternalStorageDirectory(), HIDDEN_FOLDER)
            val d = File(base, "grabaciones")
            if (!d.exists()) d.mkdirs()
            val nomedia = File(base, ".nomedia")
            if (!nomedia.exists()) try { nomedia.createNewFile() } catch (_: Exception) {}
            return d
        }
        // Respaldo si no se concedió "Acceso a todos los archivos": carpeta
        // propia de la app (tampoco sale en la Galería, pero solo se ve
        // desde dentro de la app o con un explorador con permiso de root).
        val d = File(ctx.getExternalFilesDir(null), "grabaciones")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun qualityLabel(q: String) = when (q) {
        "480" -> "480p (ahorra espacio)"
        "1080" -> "1080p (mejor calidad)"
        else -> "720p (equilibrado)"
    }

    fun clips(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".mp4") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun totalBytes(ctx: Context): Long = clips(ctx).sumOf { it.length() }

    fun enforceStorageLimit(ctx: Context) {
        val limit = (maxStorageGB * 1024L * 1024L * 1024L).toLong()
        val files = clips(ctx).sortedBy { it.lastModified() }.toMutableList()
        var total = files.sumOf { it.length() }
        var i = 0
        while (total > limit && i < files.size) {
            val f = files[i]
            total -= f.length()
            f.delete()
            i++
        }
    }

    fun human(bytes: Long): String {
        val mb = bytes / 1048576.0
        return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0)
        else String.format("%.1f MB", mb)
    }
}

/**
 * Pone el teléfono en silencio total mientras graba (timbre, notificaciones,
 * sistema y vibración) y lo devuelve todo a como estaba al terminar.
 * Necesita el permiso especial "Acceso a Modo No Molestar", que el usuario
 * concede a mano en Ajustes (no se puede dar solo).
 */
object Silence {
    private var active = false
    private var prevRinger = AudioManager.RINGER_MODE_NORMAL
    private var prevFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private val streams = intArrayOf(
        AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM, AudioManager.STREAM_MUSIC
    )
    private var prevVols = IntArray(0)

    fun hasAccess(ctx: Context): Boolean {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    fun apply(ctx: Context) {
        if (active || !Store.silentMode) return
        if (!hasAccess(ctx)) return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            prevRinger = am.ringerMode
            prevFilter = nm.currentInterruptionFilter
            prevVols = IntArray(streams.size) { am.getStreamVolume(streams[it]) }
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
            am.ringerMode = AudioManager.RINGER_MODE_SILENT
            for (s in streams) try { am.setStreamVolume(s, 0, 0) } catch (_: Exception) {}
            active = true
        } catch (_: Exception) { /* sin permiso o restringido por el fabricante */ }
    }

    fun restore(ctx: Context) {
        if (!active) return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.setInterruptionFilter(prevFilter)
            am.ringerMode = prevRinger
            for (i in streams.indices) try { am.setStreamVolume(streams[i], prevVols.getOrElse(i) { 0 }, 0) } catch (_: Exception) {}
        } catch (_: Exception) {}
        active = false
    }
}
