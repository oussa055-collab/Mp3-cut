package com.mp3cut.app

import android.app.Activity
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.*
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var wave: WaveView
    private lateinit var title: TextView
    private lateinit var from: EditText
    private lateinit var to: EditText
    private var player: MediaPlayer? = null
    private var name = "audio"

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 64, 32, 32)
        }
        fun add(v: View, h: Int = -2) = box.addView(v, LinearLayout.LayoutParams(-1, h))
        fun button(t: String, f: () -> Unit) =
            add(Button(this).apply { text = t; setOnClickListener { f() } })

        title = TextView(this).apply { textSize = 18f; text = "اختار ملف MP3" }
        add(title)
        button("📂 حلّ MP3") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/mpeg"), 1)
        }
        wave = WaveView(this)
        wave.onChange = { show() }
        add(wave, 450)
        add(TextView(this).apply { text = "البداية (دقيقة:ثانية)" })
        from = EditText(this).apply { setSingleLine() }
        add(from)
        add(TextView(this).apply { text = "النهاية (دقيقة:ثانية)" })
        to = EditText(this).apply { setSingleLine() }
        add(to)
        button("✔ طبّق الوقت") { apply() }
        button("▶ اسمع القطعة / وقّف") { preview() }
        button("💾 احفظ MP3 جديد") {
            if (apply()) startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/mpeg")
                .putExtra(Intent.EXTRA_TITLE, "${name}_cut.mp3"), 2)
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }

    private fun fmt(ms: Long) =
        String.format(Locale.US, "%d:%04.1f", ms / 60000, (ms % 60000 / 100) / 10.0)

    private fun parse(s: String): Long? {
        var sec = 0.0
        for (p in s.trim().replace(',', '.').split(":"))
            sec = sec * 60 + (p.toDoubleOrNull() ?: return null)
        return (sec * 1000).toLong()
    }

    private fun show() {
        from.setText(fmt(wave.start))
        to.setText(fmt(wave.end))
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun apply(): Boolean {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return false }
        val a = parse(from.text.toString())
        val z = parse(to.text.toString())
        if (a == null || z == null || a < 0 || a >= z || a >= m.durationMs) {
            toast("الوقت غالط"); return false
        }
        // keep the exact dragged values if the text was not changed
        if (from.text.toString() != fmt(wave.start)) wave.start = a
        if (to.text.toString() != fmt(wave.end)) wave.end = z.coerceAtMost(m.durationMs)
        wave.invalidate()
        return true
    }

    private fun stop() { player?.release(); player = null }

    private fun preview() {
        if (player != null) { stop(); return }
        if (!apply()) return
        try {
            val f = File(cacheDir, "preview.mp3")
            f.outputStream().buffered().use { wave.mp3!!.cut(wave.start, wave.end, it) }
            player = MediaPlayer().apply {
                setDataSource(f.path); prepare(); start()
                setOnCompletionListener { stop() }
            }
        } catch (e: Exception) { stop(); toast("ما نجمتش نقرا القطعة") }
    }

    override fun onStop() { super.onStop(); stop() }

    override fun onActivityResult(req: Int, res: Int, i: Intent?) {
        val uri: Uri = i?.data ?: return
        if (res != RESULT_OK) return
        if (req == 1) load(uri) else try {
            val m = wave.mp3 ?: run { toast("عاود حلّ الملف"); return }
            contentResolver.openOutputStream(uri, "wt")!!.buffered()
                .use { m.cut(wave.start, wave.end, it) }
            toast("تسجّل ✅")
        } catch (e: Exception) { toast("مشكل في التسجيل") }
    }

    private fun load(uri: Uri) {
        stop()
        title.text = "استنى شوية..."
        contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst())
                name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    .substringBeforeLast('.')
        }
        Thread {
            val m = try {
                Mp3(contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            } catch (e: Throwable) { null }
            runOnUiThread {
                if (m == null || m.frames.isEmpty()) title.text = "الملف هذا ما تقراش"
                else {
                    wave.mp3 = m; wave.start = 0; wave.end = m.durationMs
                    title.text = "$name  (${fmt(m.durationMs)})"
                    show(); wave.invalidate()
                }
            }
        }.start()
    }
}
