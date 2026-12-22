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
    private var player: MediaPlayer? = null
    private var base = 0L
    private var limitMs = 0L
    private var chunkEndMs = 0L
    private var pending = false
    private var name = "audio"
    private val handler = Handler(Looper.getMainLooper())
    private val restart = Runnable { startAt(wave.playMs, limitMs) }
    private val tick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && !pending) {
                val pos = base + p.currentPosition
                if (pos >= limitMs) endPlay() else {
                    wave.playMs = pos
                    wave.invalidate()
                }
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
        clock = TextView(this).apply { textSize = 22f; text = "⏸ 0:00.0 / 0:00.0" }
        add(clock)
        wave = WaveView(this)
        wave.onChange = { show() }
        wave.onSeek = { seek(it) }
        add(wave, 450)
        playBtn = btn("▶ Play") { togglePlay() }
        row(btn("⏪ -5 ث") { seek(wave.playMs - 5000) }, playBtn,
            btn("+5 ث ⏩") { seek(wave.playMs + 5000) })
        row(btn("خذ الوقت الحالي كبداية") { setFromNow(true) },
            btn("خذ الوقت الحالي كنهاية") { setFromNow(false) })
        add(TextView(this).apply { text = "البداية (دقيقة:ثانية)" })
        from = EditText(this).apply { setSingleLine() }
        add(from)
        add(TextView(this).apply { text = "النهاية (دقيقة:ثانية)" })
        to = EditText(this).apply { setSingleLine() }
        add(to)
        add(btn("✔ طبّق الوقت") { apply() })
        add(btn("🎧 اسمع المقطع المختار / وقّف") { previewSel() })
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
        val on = player != null
        playBtn.text = if (on) "⏸ وقّف" else "▶ Play"
        val m = wave.mp3 ?: return
        clock.text = "${if (on) "▶" else "⏸"} ${fmt(wave.playMs)} / ${fmt(m.durationMs)}"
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

    private fun stopPlayer() {
        handler.removeCallbacks(restart)
        pending = false
        player?.release()
        player = null
    }

    private fun startAt(pos: Long, limit: Long) {
        val m = wave.mp3 ?: return
        stopPlayer()
        try {
            val end = minOf(limit, pos + 600_000)
            val f = File(cacheDir, "play.mp3")
            f.outputStream().buffered().use { m.cut(pos, end, it) }
            base = pos
            limitMs = limit
            chunkEndMs = end
            wave.playMs = pos
            player = MediaPlayer().apply {
                setDataSource(f.path)
                prepare()
                setOnCompletionListener { mp -> handler.post { if (player === mp) onChunkDone() } }
                start()
            }
        } catch (e: Exception) {
            stopPlayer()
            toast("خطأ: ${e.message}")
        }
    }

    private fun onChunkDone() {
        if (chunkEndMs < limitMs) startAt(chunkEndMs, limitMs) else endPlay()
    }

    private fun endPlay() {
        val sel = limitMs < (wave.mp3?.durationMs ?: 0)
        stopPlayer()
        wave.playMs = if (sel) wave.start else 0
        wave.invalidate()
    }

    private fun seek(ms: Long) {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return }
        wave.playMs = ms.coerceIn(0, m.durationMs)
        updateClock()
        wave.invalidate()
        if (player != null) {
            pending = true
            handler.removeCallbacks(restart)
            handler.postDelayed(restart, 250)
        }
    }

    private fun togglePlay() {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return }
        if (player != null) { stopPlayer(); return }
        if (wave.playMs >= m.durationMs - 300) wave.playMs = 0
        startAt(wave.playMs, m.durationMs)
    }

    private fun previewSel() {
        val m = wave.mp3 ?: run { toast("حلّ ملف قبل"); return }
        if (player != null && limitMs < m.durationMs) { stopPlayer(); return }
        if (apply()) startAt(wave.start, wave.end)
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

    override fun onStop() {
        super.onStop()
        stopPlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        stopPlayer()
    }

    override fun onActivityResult(req:
