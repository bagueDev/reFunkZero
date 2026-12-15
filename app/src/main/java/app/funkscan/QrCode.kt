package app.funkscan

/**
 * Minimaler QR-Code-Erzeuger (Byte-Modus, Fehlerkorrektur M, Version 1 bis 9, also bis 180 Zeichen).
 * Nach dem Verfahren der QR-Spezifikation ISO/IEC 18004; reicht für die Adresse der Web-Ansicht.
 */
object QrCode {
    private val ECC_PER_BLOCK = intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22) // Version 1..9, Stufe M
    private val NUM_BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5)

    /** Liefert die Modulmatrix [Zeile][Spalte], true = dunkel, oder null wenn der Text zu lang ist. */
    fun encode(text: String): Array<BooleanArray>? {
        val data = text.toByteArray(Charsets.UTF_8)
        var ver = 1
        while (ver <= 9) {
            if (dataCodewords(ver) * 8 >= 4 + 8 + data.size * 8) break
            ver++
        }
        if (ver > 9) return null
        val size = ver * 4 + 17

        // Datenbits
        val bits = ArrayList<Int>()
        fun put(v: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((v ushr i) and 1) }
        put(4, 4); put(data.size, 8)
        for (b in data) put(b.toInt() and 0xFF, 8)
        val cap = dataCodewords(ver) * 8
        put(0, minOf(4, cap - bits.size))
        while (bits.size % 8 != 0) bits.add(0)
        var pad = 0xEC
        while (bits.size < cap) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
        val dataBytes = IntArray(bits.size / 8) { i -> (0 until 8).fold(0) { a, j -> (a shl 1) or bits[i * 8 + j] } }

        val all = addEccAndInterleave(dataBytes, ver)

        val modules = Array(size) { BooleanArray(size) }
        val isFunc = Array(size) { BooleanArray(size) }
        fun setFunc(x: Int, y: Int, dark: Boolean) { modules[y][x] = dark; isFunc[y][x] = true }

        for (i in 0 until size) { setFunc(6, i, i % 2 == 0); setFunc(i, 6, i % 2 == 0) }
        for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
            for (dy in -4..4) for (dx in -4..4) {
                val xx = cx + dx; val yy = cy + dy
                if (xx in 0 until size && yy in 0 until size) setFunc(xx, yy, maxOf(Math.abs(dx), Math.abs(dy)).let { it != 2 && it != 4 })
            }
        }
        val align = alignPositions(ver, size)
        for (i in align.indices) for (j in align.indices) {
            if ((i == 0 && j == 0) || (i == 0 && j == align.size - 1) || (i == align.size - 1 && j == 0)) continue
            for (dy in -2..2) for (dx in -2..2) setFunc(align[i] + dx, align[j] + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
        }
        drawFormat(modules, isFunc, size, 0)
        if (ver >= 7) {
            var rem = ver
            for (i in 0 until 12) rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            val v = (ver shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((v ushr i) and 1) != 0
                val a = size - 11 + i % 3; val b = i / 3
                setFunc(a, b, bit); setFunc(b, a, bit)
            }
        }

        // Datenmodule im Zickzack
        var i = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) for (j in 0..1) {
                val x = right - j
                val up = ((right + 1) and 2) == 0
                val y = if (up) size - 1 - vert else vert
                if (!isFunc[y][x] && i < all.size * 8) {
                    modules[y][x] = ((all[i ushr 3] ushr (7 - (i and 7))) and 1) != 0
                    i++
                }
            }
            right -= 2
        }

        // Beste Maske wählen
        var best = 0
        var bestPenalty = Int.MAX_VALUE
        for (m in 0 until 8) {
            applyMask(modules, isFunc, size, m)
            drawFormat(modules, isFunc, size, m)
            val p = penalty(modules, size)
            if (p < bestPenalty) { bestPenalty = p; best = m }
            applyMask(modules, isFunc, size, m)
        }
        applyMask(modules, isFunc, size, best)
        drawFormat(modules, isFunc, size, best)
        return modules
    }

    private fun rawModules(ver: Int): Int {
        var r = (16 * ver + 128) * ver + 64
        if (ver >= 2) {
            val n = ver / 7 + 2
            r -= (25 * n - 10) * n - 55
            if (ver >= 7) r -= 36
        }
        return r
    }

    private fun dataCodewords(ver: Int) = rawModules(ver) / 8 - ECC_PER_BLOCK[ver - 1] * NUM_BLOCKS[ver - 1]

    private fun alignPositions(ver: Int, size: Int): IntArray {
        if (ver == 1) return IntArray(0)
        val n = ver / 7 + 2
        val step = (ver * 4 + n * 2 + 1) / (n * 2 - 2) * 2
        val r = IntArray(n)
        r[0] = 6
        var pos = size - 7
        for (i in n - 1 downTo 1) { r[i] = pos; pos -= step }
        return r
    }

    private fun mul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun divisor(degree: Int): IntArray {
        val r = IntArray(degree)
        r[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in r.indices) {
                r[j] = mul(r[j], root)
                if (j + 1 < r.size) r[j] = r[j] xor r[j + 1]
            }
            root = mul(root, 0x02)
        }
        return r
    }

    private fun remainder(data: IntArray, div: IntArray): IntArray {
        val r = IntArray(div.size)
        for (b in data) {
            val f = b xor r[0]
            System.arraycopy(r, 1, r, 0, r.size - 1)
            r[r.size - 1] = 0
            for (i in r.indices) r[i] = r[i] xor mul(div[i], f)
        }
        return r
    }

    private fun addEccAndInterleave(data: IntArray, ver: Int): IntArray {
        val nb = NUM_BLOCKS[ver - 1]
        val ecLen = ECC_PER_BLOCK[ver - 1]
        val total = rawModules(ver) / 8
        val shortCount = nb - total % nb
        val shortLen = total / nb
        val div = divisor(ecLen)
        val blocks = ArrayList<IntArray>()
        var k = 0
        for (i in 0 until nb) {
            val len = shortLen - ecLen + (if (i < shortCount) 0 else 1)
            val dat = data.copyOfRange(k, k + len)
            k += len
            val ecc = remainder(dat, div)
            val block = IntArray(shortLen + 1)
            System.arraycopy(dat, 0, block, 0, len)
            System.arraycopy(ecc, 0, block, if (i < shortCount) len + 1 else len, ecLen)
            blocks.add(block)
        }
        val out = ArrayList<Int>()
        for (i in 0..shortLen) for (j in 0 until nb) {
            if (i != shortLen - ecLen || j >= shortCount) out.add(blocks[j][i])
        }
        return out.toIntArray()
    }

    private fun drawFormat(m: Array<BooleanArray>, f: Array<BooleanArray>, size: Int, mask: Int) {
        val data = (0 shl 3) or mask // Stufe M = 0
        var rem = data
        for (i in 0 until 10) rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        val bits = ((data shl 10) or rem) xor 0x5412
        fun bit(i: Int) = ((bits ushr i) and 1) != 0
        fun s(x: Int, y: Int, d: Boolean) { m[y][x] = d; f[y][x] = true }
        for (i in 0..5) s(8, i, bit(i))
        s(8, 7, bit(6)); s(8, 8, bit(7)); s(7, 8, bit(8))
        for (i in 9..14) s(14 - i, 8, bit(i))
        for (i in 0..7) s(size - 1 - i, 8, bit(i))
        for (i in 8..14) s(8, size - 15 + i, bit(i))
        s(8, size - 8, true)
    }

    private fun applyMask(m: Array<BooleanArray>, f: Array<BooleanArray>, size: Int, mask: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            val inv = when (mask) {
                0 -> (x + y) % 2 == 0
                1 -> y % 2 == 0
                2 -> x % 3 == 0
                3 -> (x + y) % 3 == 0
                4 -> (x / 3 + y / 2) % 2 == 0
                5 -> x * y % 2 + x * y % 3 == 0
                6 -> (x * y % 2 + x * y % 3) % 2 == 0
                else -> ((x + y) % 2 + x * y % 3) % 2 == 0
            }
            if (inv && !f[y][x]) m[y][x] = !m[y][x]
        }
    }

    private fun penalty(m: Array<BooleanArray>, size: Int): Int {
        var p = 0
        val finderA = booleanArrayOf(true, false, true, true, true, false, true, false, false, false, false)
        val finderB = finderA.reversedArray()
        for (dir in 0..1) {
            for (a in 0 until size) {
                fun at(b: Int) = if (dir == 0) m[a][b] else m[b][a]
                var run = 1
                for (b in 1 until size) {
                    if (at(b) == at(b - 1)) { run++; if (run == 5) p += 3 else if (run > 5) p++ } else run = 1
                }
                for (b in 0..size - 11) {
                    var ma = true; var mb = true
                    for (k in 0 until 11) {
                        if (at(b + k) != finderA[k]) ma = false
                        if (at(b + k) != finderB[k]) mb = false
                    }
                    if (ma) p += 40
                    if (mb) p += 40
                }
            }
        }
        for (y in 0 until size - 1) for (x in 0 until size - 1) {
            val c = m[y][x]
            if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) p += 3
        }
        var dark = 0
        for (row in m) for (c in row) if (c) dark++
        val total = size * size
        val k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1
        p += maxOf(0, k) * 10
        return p
    }
}
