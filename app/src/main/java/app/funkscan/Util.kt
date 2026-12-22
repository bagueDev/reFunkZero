package app.funkscan

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Farbpalette für hellen und dunklen Modus (Einstellung "dark", Menü ⋮ > Dunkles Design). */
object Pal {
    @Volatile var dark = false
    fun load(ctx: Context) { dark = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("dark", false) }
    fun save(ctx: Context, on: Boolean) { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("dark", on).apply(); dark = on }
    val text get() = if (dark) Color.rgb(0xEC, 0xEF, 0xEE) else Color.BLACK
    val sub get() = if (dark) Color.rgb(0xB8, 0xC4, 0xC1) else Color.DKGRAY
    val hint get() = if (dark) Color.rgb(0x8A, 0x96, 0x93) else Color.GRAY
    val grid get() = if (dark) Color.rgb(0x3A, 0x47, 0x44) else Color.LTGRAY
    val tabBar get() = if (dark) Color.rgb(0x1E, 0x28, 0x26) else Color.rgb(0xEE, 0xEE, 0xEE)
    val btnOff get() = if (dark) Color.rgb(0x2B, 0x36, 0x33) else Color.rgb(0xDD, 0xDD, 0xDD)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun ByteArray.toHex(sep: String = ""): String =
    joinToString(sep) { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.GERMANY)
fun fmtTime(ms: Long): String = timeFmt.format(Date(ms))

fun freqToChannel(f: Int): Int = when {
    f == 2484 -> 14
    f in 2412..2472 -> (f - 2412) / 5 + 1
    f in 5000..5900 -> (f - 5000) / 5
    f in 5955..7115 -> (f - 5950) / 5
    else -> -1
}

fun freqToBand(f: Int): String = when {
    f < 3000 -> "2,4 GHz"
    f < 5900 -> "5 GHz"
    else -> "6 GHz"
}

/** Macht aus der ScanResult.capabilities-Zeichenkette eine lesbare Verschlüsselungsangabe. */
fun securityLabel(caps: String): String {
    val c = caps.uppercase(Locale.US)
    val protos = ArrayList<String>()
    if ("SAE" in c || "WPA3" in c) protos += "WPA3"
    if ("WPA2" in c || "RSN" in c) protos += "WPA2"
    if ("[WPA-" in c || "[WPA]" in c) protos += "WPA"
    if ("WEP" in c) protos += "WEP"
    if ("OWE" in c) protos += "OWE"
    if (protos.isEmpty()) return "Offen"
    val sb = StringBuilder(protos.joinToString("/"))
    when {
        "EAP" in c -> sb.append("-Enterprise")
        "PSK" in c -> sb.append("-PSK")
        "SAE" in c -> sb.append("-SAE")
    }
    val ciphers = ArrayList<String>()
    if ("CCMP" in c) ciphers += "CCMP"
    if ("TKIP" in c) ciphers += "TKIP"
    if (ciphers.isNotEmpty()) sb.append(" (").append(ciphers.joinToString("+")).append(")")
    if ("WPS" in c) sb.append(", WPS")
    return sb.toString()
}

fun signalColor(dbm: Int): Int = when {
    dbm >= -60 -> Color.rgb(0x2E, 0x7D, 0x32)
    dbm >= -75 -> Color.rgb(0xEF, 0x8F, 0x00)
    else -> Color.rgb(0xC6, 0x28, 0x28)
}

interface Tab {
    val title: String
    val view: View
    /** Wird bei jeder Änderung von Activity-Zustand oder Tab-Auswahl aufgerufen (idempotent). */
    fun setActive(resumed: Boolean, selected: Boolean)
}

/** Dreizeilige Listenzeile (Titel, Detail, Nebeninfo). */
class RowAdapter<T>(
    private val ctx: Context,
    private val bind: (T, TextView, TextView, TextView) -> Unit
) : BaseAdapter() {
    var items: List<T> = emptyList()
        set(v) { field = v; notifyDataSetChanged() }

    override fun getCount() = items.size
    override fun getItem(position: Int): Any = items[position] as Any
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val row: LinearLayout
        if (convertView == null) {
            row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
            }
            row.addView(TextView(ctx).apply { textSize = 16f; setTypeface(typeface, Typeface.BOLD) })
            row.addView(TextView(ctx).apply { textSize = 13f; typeface = Typeface.MONOSPACE })
            row.addView(TextView(ctx).apply { textSize = 12f; setTextColor(Pal.hint) })
        } else {
            row = convertView as LinearLayout
        }
        val t1 = row.getChildAt(0) as TextView
        val t2 = row.getChildAt(1) as TextView
        val t3 = row.getChildAt(2) as TextView
        t1.setTextColor(Pal.text)
        t2.setTextColor(Pal.sub)
        t3.setTextColor(Pal.hint)
        t3.visibility = View.VISIBLE
        @Suppress("UNCHECKED_CAST")
        bind(items[position], t1, t2, t3)
        return row
    }
}

/** Kopfzeile im Querformat auf eine Zeile einklappen. Ein Tipp klappt sie auf und wieder zu. */
fun android.widget.TextView.setLandscapeCollapse(land: Boolean) {
    if (!land) {
        maxLines = Int.MAX_VALUE
        ellipsize = null
        setOnClickListener(null)
        isClickable = false
        return
    }
    maxLines = 1
    ellipsize = android.text.TextUtils.TruncateAt.END
    setOnClickListener {
        val collapsed = maxLines == 1
        maxLines = if (collapsed) Int.MAX_VALUE else 1
        ellipsize = if (collapsed) null else android.text.TextUtils.TruncateAt.END
    }
}

/**
 * Inhaltsbereich, der im Hochformat untereinander (Reihenfolge wie hinzugefügt) und im Querformat nebeneinander
 * anordnet: [primary] steht links mit [primaryWeight], alle anderen teilen sich den Rest.
 * Unsichtbare (GONE) Kinder zählen im Gewicht nicht mit.
 */
class AdaptiveBody(
    ctx: android.content.Context,
    private val primary: android.view.View,
    private val primaryWeight: Float,
    private val portrait: Map<android.view.View, android.widget.LinearLayout.LayoutParams> = emptyMap(),
    private val onOrientation: (Boolean) -> Unit
) : android.widget.LinearLayout(ctx) {
    private var land: Boolean? = null
    private var original: List<android.view.View>? = null

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        // Ausrichtung des Bildschirms, nicht der eigenen Größe (sonst schaltet ein hoher Kopfbereich hin und her)
        val dm = resources.displayMetrics
        val l = dm.widthPixels > dm.heightPixels
        if (l == land) return
        land = l
        val kids = original ?: (0 until childCount).map { getChildAt(it) }.also { original = it }
        removeAllViews()
        orientation = if (l) HORIZONTAL else VERTICAL
        val order = if (l) listOf(primary) + kids.filter { it !== primary } else kids
        for (k in order) {
            val lp = if (l) LayoutParams(0, -1, if (k === primary) primaryWeight else 1f - primaryWeight)
            else portrait[k]?.let { LayoutParams(it) } ?: LayoutParams(-1, 0, 1f)
            addView(k, lp)
        }
        onOrientation(l)
    }
}

/** QR-Matrix als Bild mit weißem Rand (4 Module), höchstens etwa maxPx breit. */
fun qrBitmap(m: Array<BooleanArray>, maxPx: Int): android.graphics.Bitmap {
    val q = 4
    val n = m.size + 2 * q
    val scale = maxOf(2, maxPx / n)
    val w = n * scale
    val px = IntArray(w * w) { Color.WHITE }
    for (y in m.indices) for (x in m.indices) if (m[y][x])
        for (dy in 0 until scale) for (dx in 0 until scale) px[((y + q) * scale + dy) * w + (x + q) * scale + dx] = Color.BLACK
    return android.graphics.Bitmap.createBitmap(px, w, w, android.graphics.Bitmap.Config.ARGB_8888)
}
