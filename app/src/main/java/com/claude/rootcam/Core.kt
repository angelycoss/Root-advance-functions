package com.claude.rootcam

import android.content.Context
import android.content.SharedPreferences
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

    fun qualityLabel(q: String) = when (q) {
        "480" -> "480p (ahorra espacio)"
        "1080" -> "1080p (mejor calidad)"
        else -> "720p (equilibrado)"
    }

    fun dir(ctx: Context): File {
        val d = File(ctx.getExternalFilesDir(null), "grabaciones")
        if (!d.exists()) d.mkdirs()
        return d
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
