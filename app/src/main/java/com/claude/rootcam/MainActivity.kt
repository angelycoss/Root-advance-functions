package com.claude.rootcam

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private lateinit var clipsBox: LinearLayout
    private lateinit var statusText: TextView
    private val grey = Color.parseColor("#666666")
    private val green = Color.parseColor("#1E8E3E")
    private val red = Color.parseColor("#D93025")

    private val permLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)

        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 64)
        }
        scroll.addView(root)
        setContentView(scroll)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun needsPerms(): Array<String> {
        val list = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        return list.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    private fun text(parent: ViewGroup, s: String, size: Float = 14f, bold: Boolean = false, color: Int = Color.BLACK): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD)
        t.setPadding(0, 10, 0, 10)
        parent.addView(t)
        return t
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(28, 28, 28, 28)
        c.setBackgroundColor(Color.parseColor("#F3F3F3"))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, 28)
        root.addView(c, lp)
        return c
    }

    private fun btn(parent: ViewGroup, label: String, primary: Boolean = true, action: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        if (primary) {
            b.setBackgroundColor(Color.parseColor("#1A73E8"))
            b.setTextColor(Color.WHITE)
        }
        b.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 10, 0, 10)
        parent.addView(b, lp)
        return b
    }

    private fun sw(parent: ViewGroup, label: String, value: Boolean, onChange: (Boolean) -> Unit): Switch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val t = TextView(this); t.text = label; t.textSize = 14f
        val lpT = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(t, lpT)
        val s = Switch(this)
        s.isChecked = value
        s.setOnCheckedChangeListener { _, v -> onChange(v) }
        row.addView(s)
        parent.addView(row)
        return s
    }

    private fun choice(parent: ViewGroup, label: String, options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
        text(parent, label, 13f, true)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((value, text) in options) {
            val b = Button(this)
            b.text = text
            b.textSize = 11f
            if (value == current) {
                b.setBackgroundColor(Color.parseColor("#1A73E8"))
                b.setTextColor(Color.WHITE)
            }
            b.setOnClickListener { onPick(value); render() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(4, 0, 4, 0)
            row.addView(b, lp)
        }
        parent.addView(row)
    }

    private fun askNumber(title: String, current: Float, onSet: (Float) -> Unit) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        input.setText(if (current == current.toInt().toFloat()) current.toInt().toString() else current.toString())
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val v = input.text.toString().toFloatOrNull()
                if (v != null) onSet(v)
                render()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun render() {
        root.removeAllViews()

        text(root, "RootCam", 22f, true)
        text(root, "Cámara de seguridad en segundo plano", 13f, false, grey)

        // Estado
        val cEstado = card()
        statusText = text(cEstado, if (Store.running) "● Grabando" else "○ Detenida", 16f, true, if (Store.running) green else grey)
        if (Store.lastError.isNotEmpty()) {
            text(cEstado, "Último error: ${Store.lastError}", 12f, false, red)
        }
        val missing = needsPerms()
        if (missing.isNotEmpty()) {
            text(cEstado, "Faltan permisos de cámara/micrófono/notificaciones.", 12f, false, red)
            btn(cEstado, "Dar permisos") { permLauncher.launch(missing) }
        } else if (Store.running) {
            btn(cEstado, "Detener grabación", false) {
                startService(Intent(this, RecordService::class.java).setAction(RecordService.ACTION_STOP))
                Store.lastError = ""
                render()
            }
        } else {
            btn(cEstado, "Iniciar grabación") {
                Store.lastError = ""
                val svc = Intent(this, RecordService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
                render()
            }
        }
        text(cEstado, "Android muestra siempre un aviso de cámara/micrófono en uso y una notificación mientras graba; eso no se puede ocultar.", 11f, false, grey)

        // Ajustes
        val cAjustes = card()
        text(cAjustes, "Ajustes", 16f, true)
        choice(cAjustes, "Calidad de vídeo", listOf("480" to "480p", "720" to "720p", "1080" to "1080p"), Store.quality) { Store.quality = it }
        sw(cAjustes, "Grabar con audio", Store.audio) { Store.audio = it }
        choice(cAjustes, "Cámara", listOf("back" to "Trasera", "front" to "Delantera"), Store.facing) { Store.facing = it }
        val segRow = LinearLayout(this); segRow.orientation = LinearLayout.HORIZONTAL; segRow.gravity = Gravity.CENTER_VERTICAL
        val segT = TextView(this); segT.text = "Duración de cada clip: ${Store.segmentMinutes} min"; segT.textSize = 13f
        segRow.addView(segT, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val segB = Button(this); segB.text = "Cambiar"; segB.textSize = 11f
        segB.setOnClickListener { askNumber("Minutos por clip", Store.segmentMinutes.toFloat()) { Store.segmentMinutes = it.toInt() } }
        segRow.addView(segB)
        cAjustes.addView(segRow)
        val gbRow = LinearLayout(this); gbRow.orientation = LinearLayout.HORIZONTAL; gbRow.gravity = Gravity.CENTER_VERTICAL
        val gbT = TextView(this); gbT.text = "Límite de almacenamiento: ${Store.maxStorageGB.toInt()} GB"; gbT.textSize = 13f
        gbRow.addView(gbT, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gbB = Button(this); gbB.text = "Cambiar"; gbB.textSize = 11f
        gbB.setOnClickListener { askNumber("Límite en GB", Store.maxStorageGB) { Store.maxStorageGB = it } }
        gbRow.addView(gbB)
        cAjustes.addView(gbRow)
        text(cAjustes, "Al llegar al límite se borran los clips más viejos.", 11f, false, grey)
        sw(cAjustes, "Iniciar grabación sola al encender el teléfono", Store.autoStartOnBoot) { Store.autoStartOnBoot = it }

        // Silencio y "No molestar"
        val cSil = card()
        text(cSil, "Silencio total al grabar", 16f, true)
        sw(cSil, "Silenciar timbre, notificaciones y vibración mientras graba", Store.silentMode) { Store.silentMode = it }
        if (!Silence.hasAccess(this)) {
            text(cSil, "Falta el permiso especial de \"Acceso a Modo No Molestar\". Android obliga a darlo a mano, no se puede pedir con un botón normal.", 11f, false, red)
            btn(cSil, "Abrir ajustes de Modo No Molestar", false) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        } else {
            text(cSil, "Permiso concedido. Al pulsar \"Iniciar grabación\" el teléfono queda en silencio total (incluida la vibración) y vuelve a como estaba al detenerla.", 11f, false, grey)
        }

        // Carpeta de las grabaciones
        val cFolder = card()
        text(cFolder, "Dónde se guardan los clips", 16f, true)
        if (Store.hasAllFilesAccess()) {
            text(cFolder, "Carpeta: almacenamiento del teléfono / .rootcam / grabaciones (oculta: no sale en la Galería; se ve en \"Mis archivos\" activando \"mostrar archivos ocultos\").", 11f, false, grey)
        } else {
            text(cFolder, "Falta el permiso \"Acceso a todos los archivos\". Sin él, los clips se guardan dentro de la carpeta propia de la app (tampoco salen en la Galería, pero solo se ven desde aquí).", 11f, false, red)
            btn(cFolder, "Dar acceso a todos los archivos") {
                try {
                    val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    i.data = Uri.parse("package:$packageName")
                    startActivity(i)
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }

        // Cámara rápida
        val cFast = card()
        text(cFast, "Cámara rápida", 16f, true)
        choice(cFast, "Multiplicador al acelerar un clip", listOf("2" to "2x", "4" to "4x", "8" to "8x", "16" to "16x"), Store.speedUpFactor.toString()) { Store.speedUpFactor = it.toInt() }
        text(cFast, "Usa el botón \"Cámara rápida\" de cada grabación. Crea un archivo nuevo (no borra el original) y queda sin audio, porque acelerar el sonido suena mal.", 11f, false, grey)

        // Grabaciones
        val cClips = card()
        val total = Store.totalBytes(this)
        text(cClips, "Grabaciones (${Store.human(total)})", 16f, true)
        btn(cClips, "Borrar todas", false) {
            Store.clips(this).forEach { it.delete() }
            render()
        }
        clipsBox = LinearLayout(this)
        clipsBox.orientation = LinearLayout.VERTICAL
        cClips.addView(clipsBox)
        val clips = Store.clips(this)
        if (clips.isEmpty()) {
            text(clipsBox, "Todavía no hay grabaciones.", 12f, false, grey)
        } else {
            for (f in clips.take(100)) renderClipRow(clipsBox, f)
        }
    }

    private fun renderClipRow(parent: ViewGroup, f: File) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, 8, 0, 8)
        val t = TextView(this)
        t.text = "${f.name}\n${Store.human(f.length())}"
        t.textSize = 11f
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val play = Button(this); play.text = "Ver"; play.textSize = 11f
        play.setOnClickListener {
            try {
                val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                val i = Intent(Intent.ACTION_VIEW)
                i.setDataAndType(uri, "video/mp4")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(i)
            } catch (e: Exception) {
                Toast.makeText(this, "No se pudo abrir: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        row.addView(play)
        if (!f.name.contains("_x")) {
            val fast = Button(this); fast.text = "Rápida"; fast.textSize = 11f
            fast.setOnClickListener {
                val factor = Store.speedUpFactor
                Toast.makeText(this, "Generando vídeo a ${factor}x…", Toast.LENGTH_SHORT).show()
                Thread {
                    val result = VideoTools.speedUp(f, factor)
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            if (result != null) "Listo: ${result.name}" else "No se pudo acelerar este clip",
                            Toast.LENGTH_SHORT
                        ).show()
                        render()
                    }
                }.start()
            }
            row.addView(fast)
        }
        val del = Button(this); del.text = "Borrar"; del.textSize = 11f
        del.setOnClickListener { f.delete(); render() }
        row.addView(del)
        parent.addView(row)
    }
}
