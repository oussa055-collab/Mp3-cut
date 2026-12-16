package com.mp3cut.app

class Frame(val pos: Int, val len: Int, val gain: Int)

class Mp3(val data: ByteArray) {
    val frames = ArrayList<Frame>()
    var frameMs = 0.0
    val durationMs get() = (frames.size * frameMs).toLong()

    private fun b(i: Int) = data[i].toInt() and 0xFF

    private fun length(p: Int): Int {
        if (p + 4 > data.size || b(p) != 0xFF || (b(p + 1) and 0xE0) != 0xE0) return 0
        val ver = (b(p + 1) shr 3) and 3
        if (ver == 1 || ((b(p + 1) shr 1) and 3) != 1) return 0
        val bi = b(p + 2) shr 4
        val si = (b(p + 2) shr 2) and 3
        if (bi == 0 || bi == 15 || si == 3) return 0
        val v1 = ver == 3
        val br = if (v1) intArrayOf(0,32,40,48,56,64,80,96,112,128,160,192,224,256,320)[bi]
                 else intArrayOf(0,8,16,24,32,40,48,56,64,80,96,112,128,144,160)[bi]
        val sr = intArrayOf(44100, 48000, 32000)[si] / (if (v1) 1 else if (ver == 2) 2 else 4)
        return (if (v1) 144 else 72) * br * 1000 / sr + ((b(p + 2) shr 1) and 1)
    }

    private fun bits(start: Int, n: Int): Int {
        var v = 0
        for (i in start until start + n) v = (v shl 1) or ((b(i / 8) shr (7 - i % 8)) and 1)
        return v
    }

    private fun gain(p: Int): Int {
        val v1 = ((b(p + 1) shr 3) and 3) == 3
        val mono = (b(p + 3) shr 6) == 3
        val side = p + 4 + if ((b(p + 1) and 1) == 0) 2 else 0
        if (side + 12 > data.size) return 0
        val g = side * 8 + if (v1) 9 + (if (mono) 5 + 4 else 3 + 8) else 8 + (if (mono) 1 else 2)
        return if (bits(g, 12) == 0) 0 else bits(g + 21, 8)
    }

    init {
        var p = 0
        if (data.size > 10 && String(data, 0, 3) == "ID3") {
            p = 10 + ((b(6) shl 21) or (b(7) shl 14) or (b(8) shl 7) or b(9))
            if ((b(5) and 0x10) != 0) p += 10
        }
        var first = true
        while (p + 4 <= data.size) {
            val len = length(p)
            val next = p + len
            if (len == 0 || next > data.size ||
                (frames.isEmpty() && next + 4 <= data.size && length(next) == 0)) { p++; continue }
            if (first) {
                first = false
                val v1 = ((b(p + 1) shr 3) and 3) == 3
                val sr = intArrayOf(44100, 48000, 32000)[(b(p + 2) shr 2) and 3] /
                    (if (v1) 1 else if (((b(p + 1) shr 3) and 3) == 2) 2 else 4)
                frameMs = (if (v1) 1152 else 576) * 1000.0 / sr
                val head = String(data, p, minOf(len, 48), Charsets.ISO_8859_1)
                if (head.contains("Xing") || head.contains("Info") || head.contains("VBRI")) { p = next; continue }
            }
            frames.add(Frame(p, len, gain(p)))
            p = next
        }
    }

    fun cut(startMs: Long, endMs: Long, out: java.io.OutputStream) {
        val a = (startMs / frameMs).toInt().coerceIn(0, frames.size)
        val z = Math.ceil(endMs / frameMs).toInt().coerceIn(a, frames.size)
        for (i in a until z) out.write(data, frames[i].pos, frames[i].len)
    }
}
