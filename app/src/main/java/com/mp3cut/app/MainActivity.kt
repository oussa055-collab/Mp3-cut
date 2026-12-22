package com.mp3cut.app

import android.app.Activity
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.View
import android.widget.*
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var wave: WaveView
    private lateinit var title: TextView
    private lateinit var clock: TextView
    private lateinit var from: EditText
    private lateinit var to: EditText
    private lateinit var playBtn: Button
    private var main: MediaPlayer? = null
    private var clip: MediaPlayer? = null
    private var name = "audio"
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val p = main
            if (p != null && p.isPlaying) {
                wave.playMs = p.currentPosition.toLong()
                wave.invalidate()
            }
            updateClock()
            handler.postDelayed(this, 100)
        }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 64, 32, 32)
        }
        fun add(v: View, h: Int = -2) = box.addView(v, LinearLayout.LayoutParams(-1, h))
        fun btn(t: String, f: () -> Unit) =
            Button(this).apply { text = t; setOnClickListener { f() } }
        fun row(vararg views: View) = add(LinearLayout(this).apply {
            views.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        })

        title = TextView(this).apply { textSize = 18f; text = "اختار ملف MP3" }
        add(title)
        add(btn("📂 حلّ MP3") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/mpeg"), 1)
        })
        clock = TextView(this).apply { textSize = 22f; text = "▶ 0:00.0 / 0:00.0" }
        add(clock)
        wave = WaveView(this)
        wave.onChange = { show() }
        wave.onSeek = { seek(it) }
        add(wave, 450)
        playBtn = btn("▶ Play") { togglePlay() }
        row(btn("⏪ -5 ث") { skip(-5000) }, playBtn, btn("+5 ث ⏩") { skip(5000) })
        row(btn("خذ الوقت الحالي كبداية") { setFromNow(true) },
            btn("خذ الوقت الحالي كنهاية") { setFromNow(false) })
        add(TextView(this).apply { text = "البداية (دقيقة:ثانية)" })
        from = EditText(this).apply { setSingleLine() }
        add(from)
        add(TextView(this).apply { text = "النهاية (دقيقة:ثانية)" })
        to = EditText(this).apply { setSingleLine() }
        add(to)
        add(btn("✔ طبّق الوقت") { apply() })
        add(btn("🎧 اسمع المقطع المختار / وقّف") { previewClip() })
        add(btn("💾 احفظ MP3 جديد") {
            if (apply()) startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/mpeg")
                .putExtra(Intent.EXTRA_TITLE, "${name}_cut.mp3"), 2)
        })
        setContentView(ScrollView(this).apply { addView(box) })
        handler.post(tick)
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

    private fun updateClock() {
        val m = wave.mp3 ?: return
        val icon = if (main?.isPlaying == true) "▶" else "⏸"
        clock.text = "$icon ${fmt(wave.playMs)} / ${fmt(m.durationMs)}"
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun apply(): Boolean {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return false }
        val a = parse(from.text.toString())
        val z = parse(to.text.toString())
        if (a == null || z == null || a < 0 || a >= z || a >= m.durationMs) {
            toast("الوقت غالط"); return false
        }
        if (from.text.toString() != fmt(wave.start)) wave.start = a
        if (to.text.toString() != fmt(wave.end)) wave.end = z.coerceAtMost(m.durationMs)
        wave.invalidate()
        return true
    }

    private fun seek(ms: Long) {
        val m = wave.mp3 ?: return
        val t = ms.coerceIn(0, m.durationMs)
        wave.playMs = t
        main?.seekTo(t.toInt())
        updateClock()
        wave.invalidate()
    }

    private fun skip(d: Long) = seek(wave.playMs + d)

    private fun togglePlay() {
        val p = main ?: run { toast("حلّ ملف قبل"); return }
        if (p.isPlaying) p.pause() else {
            stopClip()
            if (wave.playMs >= (wave.mp3?.durationMs ?: 0) - 200) seek(0)
            p.start()
        }
        playBtn.text = if (p.isPlaying) "⏸ وقّف" else "▶ Play"
    }

    private fun setFromNow(isStart: Boolean) {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return }
        val t = wave.playMs
        if (isStart) {
            wave.start = t
            if (wave.end <= t) wave.end = m.durationMs
        } else {
            wave.end = t
            if (wave.start >= t) wave.start = 0
        }
        show()
        wave.invalidate()
    }

    private fun stopClip() { clip?.release(); clip = null }

    private fun previewClip() {
        if (clip != null) { stopClip(); return }
        if (!apply()) return
        main?.pause()
        playBtn.text = "▶ Play"
        try {
            val f = File(cacheDir, "preview.mp3")
            f.outputStream().buffered().use { wave.mp3!!.cut(wave.start, wave.end, it) }
            clip = MediaPlayer().apply {
                setDataSource(f.path); prepare(); start()
                setOnCompletionListener { stopClip() }
            }
        } catch (e: Exception) { stopClip(); toast("ما نجمتش نقرا القطعة") }
    }

    override fun onStop() {
        super.onStop()
        main?.pause()
        playBtn.text = "▶ Play"
        stopClip()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        main?.release()
        stopClip()
    }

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
        main?.release(); main = null
        stopClip()
        playBtn.text = "▶ Play"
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
            val p = try {
                MediaPlayer().apply { setDataSource(this@MainActivity, uri); prepare() }
            } catch (e: Throwable) { null }
            runOnUiThread {
                if (m == null || m.frames.isEmpty()) title.text = "الملف هذا ما تقراش"
                else {
                    wave.mp3 = m; wave.start = 0; wave.end = m.durationMs; wave.playMs = 0
                    main = p?.apply {
                        setOnCompletionListener {
                            playBtn.text = "▶ Play"
                            seek(0)
                        }
                    }
                    title.text = "$name  (${fmt(m.durationMs)})"
                    show(); wave.invalidate()
                }
            }
        }.start()
    }
}
