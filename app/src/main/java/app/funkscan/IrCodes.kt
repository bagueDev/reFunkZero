package app.funkscan

/** Erzeugt IR-Impulsfolgen (Mikrosekunden, abwechselnd An/Aus, beginnend mit An) für ConsumerIrManager. */
object IrCodes {
    class Signal(val carrierHz: Int, val pattern: IntArray)

    /** Standard-NEC (z. B. LG): Adresse, ~Adresse, Befehl, ~Befehl, LSB zuerst, 38 kHz. */
    fun nec(addr: Int, cmd: Int): Signal {
        val b = intArrayOf(addr and 0xFF, addr.inv() and 0xFF, cmd and 0xFF, cmd.inv() and 0xFF)
        return Signal(38000, frame(9000, 4500, b))
    }

    /** Samsung32: wie NEC, aber Leader 4500/4500 und die Adresse doppelt statt invertiert. */
    fun samsung(addr: Int, cmd: Int): Signal {
        val b = intArrayOf(addr and 0xFF, addr and 0xFF, cmd and 0xFF, cmd.inv() and 0xFF)
        return Signal(38000, frame(4500, 4500, b))
    }

    private fun frame(leadMark: Int, leadSpace: Int, bytes: IntArray): IntArray {
        val l = ArrayList<Int>()
        l += leadMark
        l += leadSpace
        for (byte in bytes) for (i in 0..7) {
            l += 560
            l += if ((byte shr i) and 1 == 1) 1690 else 560
        }
        l += 560   // Stoppimpuls
        l += 40000 // abschließende Pause, damit die Länge gerade ist
        return l.toIntArray()
    }

    /** Sony SIRC, 12 Bit (7 Bit Befehl + 5 Bit Adresse), 40 kHz, dreimal gesendet (45 ms Periode). */
    fun sirc(addr: Int, cmd: Int): Signal {
        val f = ArrayList<Int>()
        f += 2400
        f += 600
        val bits = (0..6).map { (cmd shr it) and 1 } + (0..4).map { (addr shr it) and 1 }
        for (b in bits) {
            f += if (b == 1) 1200 else 600
            f += 600
        }
        f[f.size - 1] += 45000 - f.sum()
        val all = ArrayList<Int>()
        repeat(3) { all += f }
        return Signal(40000, all.toIntArray())
    }

    /** Parst "0x1F", "1f" oder "1F"; null bei ungültiger Eingabe oder Wert > 0xFF. */
    fun parseHex(s: String): Int? {
        val t = s.trim().removePrefix("0x").removePrefix("0X")
        if (t.isEmpty() || t.length > 2) return null
        return t.toIntOrNull(16)
    }
}
