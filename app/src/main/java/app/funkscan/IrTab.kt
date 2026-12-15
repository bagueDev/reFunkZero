package app.funkscan

import android.app.Activity
import android.content.Context
import android.hardware.ConsumerIrManager
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.util.Locale

class IrTab(private val act: Activity) : Tab {
    override val title = "IR"

    private class Proto(
        val name: String,
        val defAddr: Int,
        val build: (Int, Int) -> IrCodes.Signal,
        val cmds: List<Pair<String, Int>>
    )

    private val protos = listOf(
        Proto("Samsung-TV (Samsung32)", 0x07, IrCodes::samsung,
            listOf("Ein/Aus" to 0x02, "Lauter" to 0x07, "Leiser" to 0x0B, "Stumm" to 0x0F, "Programm +" to 0x12, "Programm −" to 0x10)),
        Proto("LG-TV (NEC)", 0x04, IrCodes::nec,
            listOf("Ein/Aus" to 0x08, "Lauter" to 0x02, "Leiser" to 0x03, "Stumm" to 0x09, "Programm +" to 0x00, "Programm −" to 0x01)),
        Proto("Sony-TV (SIRC, 12 Bit)", 0x01, IrCodes::sirc,
            listOf("Ein/Aus" to 0x15, "Lauter" to 0x12, "Leiser" to 0x13, "Stumm" to 0x14, "Programm +" to 0x10, "Programm −" to 0x11)),
        Proto("Eigener Code (NEC)", 0x00, IrCodes::nec, emptyList())
    )

    private val ir = act.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private var current = protos[0]

    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val spinner = Spinner(act)
    private val addrField = EditText(act).apply {
        hint = "Adresse hex"; inputType = InputType.TYPE_CLASS_TEXT; setSingleLine(true)
    }
    private val cmdField = EditText(act).apply {
        hint = "Befehl hex"; inputType = InputType.TYPE_CLASS_TEXT; setSingleLine(true)
    }
    private val presets = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private val log = TextView(act).apply {
        textSize = 12f
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
    }

    /** Links: Gerät und Tasten. Rechts: eigener Code, Kamera-Test und Protokoll. Im Hochformat untereinander. */
    private val leftCol = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(spinner, LinearLayout.LayoutParams(-1, -2).apply { setMargins(act.dp(12), 0, act.dp(12), 0) })
        addView(presets)
    }

    override val view: View = ScrollView(act).apply {
        isFillViewport = true
        val rightCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(act).apply {
                text = "Eigener Befehl (Protokoll wie oben gewählt)"
                textSize = 12f
                setPadding(act.dp(12), act.dp(12), act.dp(12), 0)
            })
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(addrField, LinearLayout.LayoutParams(0, -2, 1f))
                addView(cmdField, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Button(act).apply {
                    text = "Senden"
                    setOnClickListener { sendCustom() }
                })
                setPadding(act.dp(12), 0, act.dp(12), 0)
            })
            addView(Button(act).apply {
                text = "Kamera-Test: IR 5 s blinken"
                setOnClickListener { blink() }
            }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(act.dp(12), act.dp(8), act.dp(12), 0) })
            addView(log)
        }
        addView(AdaptiveBody(
            act, leftCol, 0.5f,
            mapOf(leftCol to LinearLayout.LayoutParams(-1, -2), rightCol to LinearLayout.LayoutParams(-1, -2))
        ) { l -> status.setLandscapeCollapse(l) }.apply {
            addView(leftCol, LinearLayout.LayoutParams(-1, -2))
            addView(rightCol, LinearLayout.LayoutParams(-1, -2))
        })
    }

    init {
        val mgr = ir
        status.text = try {
            when {
                mgr == null -> "Dieses Gerät hat keinen IR-Dienst."
                !mgr.hasIrEmitter() -> "Dieses Gerät hat keinen IR-Sender."
                else -> {
                    val r = mgr.carrierFrequencies
                    "IR-Sender vorhanden. Trägerfrequenzen: " +
                        (r?.joinToString(", ") { "${it.minFrequency}–${it.maxFrequency} Hz" } ?: "unbekannt")
                }
            }
        } catch (e: Exception) {
            "IR nicht nutzbar: ${e.javaClass.simpleName} ${e.message ?: ""}"
        }
        spinner.adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, protos.map { it.name })
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = selectProto(protos[pos])
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        log.text = "Richte die IR-Lampe (Oberkante des Handys) auf das Gerät. Die IR-LED ist unsichtbar, " +
            "mit der Kamera eines zweiten Handys siehst du sie blinken.\n" +
            "Die Codes sind gängige Standardcodes und passen nicht zu jedem Modell. Das Handy kann nur senden, nicht lernen."
        selectProto(protos[0])
    }

    private fun selectProto(p: Proto) {
        current = p
        addrField.setText(String.format(Locale.US, "%02X", p.defAddr))
        presets.removeAllViews()
        p.cmds.chunked(2).forEach { row ->
            presets.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                row.forEach { (name, cmd) ->
                    addView(Button(act).apply {
                        text = name
                        setOnClickListener { cmdField.setText(String.format(Locale.US, "%02X", cmd)); sendCustom(name) }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                setPadding(act.dp(12), 0, act.dp(12), 0)
            })
        }
    }

    private fun sendCustom(name: String? = null) {
        val a = IrCodes.parseHex(addrField.text.toString())
        val c = IrCodes.parseHex(cmdField.text.toString())
        if (a == null || c == null) {
            log.text = "Ungültige Eingabe: Adresse und Befehl als Hex (00–FF)."
            return
        }
        send(current.build(a, c), "${current.name}, Adresse %02X, Befehl %02X${if (name != null) " ($name)" else ""}".format(a, c))
    }

    private fun send(sig: IrCodes.Signal, desc: String) {
        val mgr = ir
        if (mgr == null || !mgr.hasIrEmitter()) {
            log.text = "Kein IR-Sender vorhanden."
            return
        }
        val ranges = mgr.carrierFrequencies
        if (ranges != null && ranges.none { sig.carrierHz in it.minFrequency..it.maxFrequency }) {
            log.text = "Trägerfrequenz ${sig.carrierHz} Hz wird vom Gerät nicht unterstützt."
            return
        }
        try {
            mgr.transmit(sig.carrierHz, sig.pattern)
            log.text = "Gesendet: $desc (${sig.carrierHz / 1000} kHz, ${sig.pattern.size} Impulse)."
        } catch (e: Exception) {
            log.text = "Senden fehlgeschlagen: ${e.javaClass.simpleName} ${e.message ?: ""}"
        }
    }

    /** 5 s lang 100 ms an / 100 ms aus, damit man die IR-LED mit einer Kamera sehen kann. */
    private fun blink() {
        val mgr = ir
        if (mgr == null || !mgr.hasIrEmitter()) {
            log.text = "Kein IR-Sender vorhanden."
            return
        }
        log.text = "Blinke 5 s. Filme die Oberkante des Handys mit einer anderen Kamera."
        Thread {
            try {
                mgr.transmit(38000, IntArray(50) { 100_000 })
            } catch (e: Exception) {
                act.runOnUiThread { log.text = "Senden fehlgeschlagen: ${e.javaClass.simpleName} ${e.message ?: ""}" }
            }
        }.start()
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {}
}
