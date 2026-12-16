package com.mp3cut.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

class WaveView(c: Context) : View(c) {
    var mp3: Mp3? = null
    var start = 0L
    var end = 0L
    var onChange: () -> Unit = {}
    private val paint = Paint()
    private var dragStart = true

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(25, 25, 35))
        val m = mp3 ?: return
        if (m.frames.isEmpty()) return
        val w = width.coerceAtLeast(1)
        val n = m.frames.size
        val max = m.frames.maxOf { it.gain }
        val min = (max - 80).coerceAtLeast(0)
        val xs = start.toFloat() / m.durationMs * w
        val xe = end.toFloat() / m.durationMs * w
        for (x in 0 until w step 3) {
            val i = (x.toLong() * n / w).toInt()
            val j = ((x + 3L) * n / w).toInt().coerceIn(i + 1, n)
            var sum = 0f
            for (k in i until j) sum += ((m.frames[k].gain - min).coerceAtLeast(0)) / (max - min + 1f)
            val v = sum / (j - i)
            val h = v * v * height / 2 + 1
            paint.color = if (x >= xs && x <= xe) Color.rgb(0, 220, 170) else Color.GRAY
            c.drawRect(x.toFloat(), height / 2 - h, x + 2f, height / 2 + h, paint)
        }
        paint.color = Color.YELLOW
        for (x in floatArrayOf(xs, xe)) {
            c.drawRect(x - 3, 0f, x + 3, height.toFloat(), paint)
            c.drawCircle(x, height - 20f, 20f, paint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val m = mp3 ?: return false
        val t = (e.x / width * m.durationMs).toLong().coerceIn(0, m.durationMs)
        if (e.action == MotionEvent.ACTION_DOWN) {
            dragStart = Math.abs(t - start) < Math.abs(t - end)
            parent.requestDisallowInterceptTouchEvent(true)
        }
        if (dragStart) start = t.coerceAtMost(end) else end = t.coerceAtLeast(start)
        invalidate()
        onChange()
        return true
    }
}
