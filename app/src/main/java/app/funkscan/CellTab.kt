package app.funkscan

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoWcdma
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

@Suppress("DEPRECATION")
class CellTab(private val act: Activity) : Tab {
    override val title = "Mobil"

    private data class Row(
        val tech: String, val registered: Boolean, val cellId: Int, val area: Int, val pci: Int,
        val mcc: Int, val mnc: Int, val dbm: Int, val level: Int, val ta: Int
    )

    private val tm = act.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val handler = Handler(Looper.getMainLooper())

    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val graph = SignalGraphView(act)
    private val adapter = RowAdapter<Row>(act) { r, t1, t2, t3 ->
        t1.text = "${r.tech}  ${if (r.registered) "(verbunden)" else "(Nachbarzelle)"}"
        t2.text = "Zelle ${CellUtil.idText(r.cellId)}   ${if (r.tech == "LTE") "TAC" else "LAC"} ${CellUtil.idText(r.area)}   " +
            "${if (r.tech == "LTE") "PCI" else "PSC"} ${CellUtil.idText(r.pci)}\nMCC/MNC ${CellUtil.idText(r.mcc)}/${CellUtil.idText(r.mnc)}"
        val sb = StringBuilder()
        sb.append(if (CellUtil.validDbm(r.dbm)) "${r.dbm} dBm" else "kein Pegel")
        if (r.level in 0..4) sb.append("   Level ${r.level}/4")
        if (CellUtil.validId(r.ta)) sb.append("   Timing Advance ${r.ta}")
        t3.text = sb.toString()
        t3.setTextColor(if (CellUtil.validDbm(r.dbm)) cellColor(r.dbm) else Pal.hint)
        t1.setTextColor(if (r.registered) Pal.text else Pal.hint)
    }
    private val list = ListView(act).apply { adapter = this@CellTab.adapter }
    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(AdaptiveBody(act, list, 0.55f, mapOf(graph to LinearLayout.LayoutParams(-1, act.dp(110)))) { l ->
            status.setLandscapeCollapse(l)
        }.apply {
            addView(graph, LinearLayout.LayoutParams(-1, act.dp(110)))
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun cellColor(dbm: Int) = when (CellUtil.grade(dbm)) {
        3 -> Color.rgb(0x2E, 0x7D, 0x32)
        2 -> Color.rgb(0xEF, 0x8F, 0x00)
        else -> Color.rgb(0xC6, 0x28, 0x28)
    }

    private var running = false
    private var serviceState = -1
    private var sigLevel = -1
    private var sigGsmAsu = 99
    private val history = ArrayList<Int?>()
    private var lastLogTime = 0L
    private var lastLogCell = -2

    private val listener = object : PhoneStateListener() {
        override fun onServiceStateChanged(s: ServiceState) { serviceState = s.state }
        override fun onSignalStrengthsChanged(s: SignalStrength) {
            sigLevel = try { s.level } catch (_: Throwable) { -1 }
            sigGsmAsu = s.gsmSignalStrength
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            refresh()
            handler.postDelayed(this, 2000)
        }
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        // Der Tab läuft auch im Hintergrund der anderen Tabs, damit das Log lückenlos ist
        if (resumed) start() else stop()
    }

    private fun start() {
        if (running) return
        running = true
        try {
            tm?.listen(listener, PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
        } catch (_: SecurityException) {
        }
        handler.post(tick)
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(tick)
        try { tm?.listen(listener, PhoneStateListener.LISTEN_NONE) } catch (_: Exception) {}
    }

    private fun parse(info: CellInfo): Row? = when (info) {
        is CellInfoLte -> {
            val id = info.cellIdentity
            val ss = info.cellSignalStrength
            Row("LTE", info.isRegistered, id.ci, id.tac, id.pci, id.mcc, id.mnc, ss.dbm, ss.level, ss.timingAdvance)
        }
        is CellInfoWcdma -> {
            val id = info.cellIdentity
            val ss = info.cellSignalStrength
            Row("UMTS", info.isRegistered, id.cid, id.lac, id.psc, id.mcc, id.mnc, ss.dbm, ss.level, Int.MAX_VALUE)
        }
        is CellInfoGsm -> {
            val id = info.cellIdentity
            val ss = info.cellSignalStrength
            Row("GSM", info.isRegistered, id.cid, id.lac, Int.MAX_VALUE, id.mcc, id.mnc, ss.dbm, ss.level, Int.MAX_VALUE)
        }
        else -> Row("andere", info.isRegistered, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, -1, Int.MAX_VALUE)
    }

    @SuppressLint("MissingPermission") // t.networkType ist gegen SecurityException abgesichert; READ_PHONE_STATE wird nicht angefordert
    private fun refresh() {
        val t = tm
        if (t == null) {
            status.text = "Dieses Gerät hat keinen Mobilfunk-Dienst."
            return
        }
        val netType = try { t.networkType } catch (_: SecurityException) { TelephonyManager.NETWORK_TYPE_UNKNOWN }
        val sim = t.simState
        val sb = StringBuilder()
        sb.append("SIM: ${CellUtil.simStateName(sim)}")
        if (sim == TelephonyManager.SIM_STATE_ABSENT) {
            sb.append("\nOhne SIM bucht sich das Modem nicht ins Netz ein. Bitte SIM einlegen und das Handy neu starten, falls sie nicht erkannt wird.")
        }
        val opName = t.networkOperatorName
        val opNum = t.networkOperator
        sb.append("\nNetz: ${if (!opName.isNullOrEmpty()) opName else "-"}${if (!opNum.isNullOrEmpty()) " ($opNum)" else ""}")
        sb.append("   Technik: ${CellUtil.networkTypeName(netType)}")
        if (t.isNetworkRoaming) sb.append("   ROAMING")
        sb.append("\nDienst: ${CellUtil.serviceStateName(serviceState)}")

        // Zellen
        val rows = ArrayList<Row>()
        var denied = false
        try {
            t.allCellInfo?.forEach { ci -> parse(ci)?.let { rows += it } }
        } catch (_: SecurityException) {
            denied = true
        }
        if (denied) sb.append("\nStandort-Berechtigung fehlt, daher keine Zelldaten.")
        rows.sortWith(compareByDescending<Row> { it.registered }.thenByDescending { if (CellUtil.validDbm(it.dbm)) it.dbm else -999 })
        adapter.items = rows

        // Pegel der verbundenen Zelle, sonst GSM-ASU aus der Signalstärke als Notlösung
        val reg = rows.firstOrNull { it.registered }
        var dbm: Int? = reg?.takeIf { CellUtil.validDbm(it.dbm) }?.dbm
        if (dbm == null) dbm = CellUtil.gsmAsuToDbm(sigGsmAsu)
        history.add(dbm)
        if (history.size > 90) history.removeAt(0)
        graph.values = ArrayList(history)
        if (Live.on) Live.setCell(
            opName ?: "", CellUtil.networkTypeName(netType), dbm, sigLevel, history,
            rows.map { Live.CellRow(it.tech, it.registered, if (CellUtil.validDbm(it.dbm)) it.dbm else null, it.level) }
        )

        sb.append("\nSignal: ${if (dbm != null) "$dbm dBm" else "-"}")
        if (sigLevel in 0..4) sb.append("  (Level $sigLevel/4)")
        sb.append("\nZellen: ${rows.size}   Log: ${LogStore.cell.size} Messungen")
        if (rows.isEmpty() && sim != TelephonyManager.SIM_STATE_ABSENT) {
            sb.append("\nDas Modem liefert keine Zellliste. Auf manchen Samsung-Geräten ist sie leer.")
        }
        status.text = sb.toString()

        // Loggen (mind. alle 3 s oder bei Zellwechsel), nur mit gültigem Pegel
        val now = System.currentTimeMillis()
        if (dbm != null && reg != null || dbm != null && sim != TelephonyManager.SIM_STATE_ABSENT) {
            val cid = reg?.cellId ?: -1
            if (now - lastLogTime >= 3000 || cid != lastLogCell) {
                lastLogTime = now
                lastLogCell = cid
                LogStore.addCell(
                    CellObs(
                        now, reg?.tech ?: CellUtil.networkTypeName(netType),
                        reg?.mcc ?: -1, reg?.mnc ?: -1, reg?.area ?: -1, reg?.cellId ?: -1, reg?.pci ?: -1,
                        dbm, reg?.level ?: sigLevel, LogStore.currentPos()
                    )
                )
            }
        }
    }
}
