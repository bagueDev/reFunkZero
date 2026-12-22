package app.funkscan

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.nfc.tech.NfcA
import android.nfc.tech.NfcB
import android.nfc.tech.NfcF
import android.nfc.tech.NfcV
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import java.nio.charset.Charset
import java.util.Locale

class NfcTab(private val act: Activity) : Tab {
    override val title = "NFC"

    private data class Entry(val time: Long, val uid: String, val type: String, val details: String)

    private val adapter0: NfcAdapter? = NfcAdapter.getDefaultAdapter(act)

    private val status = TextView(act).apply {
        textSize = 13f
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val settingsBtn = Button(act).apply {
        text = "NFC-Einstellungen öffnen"
        visibility = View.GONE
        setOnClickListener { act.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
    }
    private val detailHint = "Tag an die Geräterückseite halten, oder rechts einen Verlaufseintrag antippen. Hier erscheinen dann die Details."
    private val detail = TextView(act).apply {
        text = detailHint
        textSize = 12f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(4), act.dp(12), act.dp(8))
        setTextIsSelectable(true)
    }
    private val adapter = RowAdapter<Entry>(act) { e, t1, t2, t3 ->
        t1.text = "${fmtTime(e.time)}  ${e.uid}"
        t2.text = e.type
        t3.visibility = View.GONE
    }
    private val list = ListView(act).apply {
        adapter = this@NfcTab.adapter
        setOnItemClickListener { _, _, pos, _ -> detail.text = history[pos].details }
    }
    @Volatile private var pendingWrite: NdefMessage? = null
    @Volatile private var overwriteAllowed = false

    private val writeBtn = Button(act).apply {
        text = "Auf Tag schreiben …"
        setOnClickListener { if (pendingWrite != null) cancelWrite() else showWriteDialog() }
    }

    private val cardBtn = Button(act).apply {
        text = "Visitenkarte …"
        setOnClickListener { showCardDialog() }
    }

    private fun startWrite(msg: NdefMessage, overwrite: Boolean) {
        overwriteAllowed = overwrite
        pendingWrite = msg
        writeBtn.text = "Schreibmodus abbrechen"
        status.text = "SCHREIBMODUS (${msg.byteArrayLength} Byte): Tag jetzt auflegen."
    }

    /** Visitenkarte eingeben, dann auf einen Tag schreiben oder als QR-Code zeigen. Eingaben bleiben nur auf dem Handy. */
    @SuppressLint("ResourceType") // feste RadioButton-IDs (1/2/3) mit Absicht in lokaler RadioGroup
    private fun showCardDialog() {
        val prefs = act.getSharedPreferences("vcard", android.content.Context.MODE_PRIVATE)
        val txt = android.text.InputType.TYPE_CLASS_TEXT
        fun field(key: String, label: String, type: Int) = EditText(act).apply {
            hint = label
            inputType = type
            setText(prefs.getString(key, ""))
        }
        val name = field("name", "Name", txt or android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME)
        val phone = field("phone", "Telefon (optional)", android.text.InputType.TYPE_CLASS_PHONE)
        val email = field("email", "E-Mail (optional)", txt or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val web = field("web", "Webseite (optional)", txt or android.text.InputType.TYPE_TEXT_VARIATION_URI)
        val org = field("org", "Firma (optional)", txt or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        val fields = listOf("name" to name, "phone" to phone, "email" to email, "web" to web, "org" to org)
        val info = TextView(act).apply { textSize = 12f; setTextColor(Pal.hint) }
        val over = CheckBox(act).apply { text = "Vorhandene Daten auf dem Tag überschreiben" }
        fun card() = VCard.build(name.text.toString(), phone.text.toString(), email.text.toString(), web.text.toString(), org.text.toString())
        val kind = RadioGroup(act).apply {
            addView(RadioButton(act).apply { id = 1; text = "Tag für alle Handys (Link, braucht Internet)" })
            addView(RadioButton(act).apply { id = 2; text = "Tag nur für Android (ohne Internet)" })
            check(1)
        }
        fun message() = NdefMessage(
            if (kind.checkedRadioButtonId == 2) NdefRecord.createMime(VCard.MIME, card().toByteArray(Charsets.UTF_8))
            else NdefRecord.createUri(VCard.link(name.text.toString(), phone.text.toString(), email.text.toString(), web.text.toString(), org.text.toString()))
        )
        fun update() {
            val n = message().byteArrayLength
            val tag = when {
                n <= 137 -> "passt auf NTAG213, NTAG215 und NTAG216"
                n <= 492 -> "zu groß für NTAG213, passt auf NTAG215 und NTAG216"
                n <= 868 -> "passt nur auf NTAG216"
                else -> "zu groß für NTAG-Tags"
            }
            val qr = if (QrCode.encode(card()) != null) "QR-Code: passt" else "QR-Code: zu lang, bitte kürzen"
            info.text = "NFC-Tag: $n Byte, $tag\n$qr\nWer den Tag oder QR-Code liest, sieht alle Angaben."
        }
        val watcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) = update()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(20), act.dp(8), act.dp(20), 0)
            fields.forEach { (_, f) -> f.addTextChangedListener(watcher); addView(f) }
            addView(kind)
            addView(info)
            addView(over)
        }
        kind.setOnCheckedChangeListener { _, _ -> update() }
        update()
        val dlg = AlertDialog.Builder(act)
            .setTitle("Visitenkarte")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("Auf Tag", null)
            .setNeutralButton("QR-Code", null)
            .setNegativeButton("Abbrechen", null)
            .create()
        // Alle Felder geleert: gespeicherte Angaben löschen
        dlg.setOnDismissListener { if (fields.all { (_, f) -> f.text.isBlank() }) prefs.edit().clear().apply() }
        dlg.show()
        // Eigene Listener, damit der Dialog bei fehlenden oder zu langen Angaben offen bleibt
        fun ready(): Boolean {
            if (name.text.isBlank()) {
                name.error = "Bitte einen Namen eingeben"
                name.requestFocus()
                return false
            }
            prefs.edit().apply { fields.forEach { (k, f) -> putString(k, f.text.toString().trim()) } }.apply()
            return true
        }
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (ready()) {
                if (adapter0?.isEnabled != true) {
                    Toast.makeText(act, "NFC ist aus oder nicht vorhanden. Der QR-Code geht trotzdem.", Toast.LENGTH_LONG).show()
                } else {
                    startWrite(message(), over.isChecked)
                    dlg.dismiss()
                }
            }
        }
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (ready()) {
                val m = QrCode.encode(card())
                if (m == null) Toast.makeText(act, "Zu lang für den QR-Code, bitte Angaben kürzen", Toast.LENGTH_LONG).show()
                else { dlg.dismiss(); showCardQr(name.text.toString().trim(), m) }
            }
        }
    }

    private fun showCardQr(name: String, m: Array<BooleanArray>) {
        val dm = act.resources.displayMetrics
        val img = android.widget.ImageView(act).apply {
            setImageBitmap(qrBitmap(m, (minOf(dm.widthPixels, dm.heightPixels) * 0.7f).toInt()))
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            adjustViewBounds = true
            setPadding(act.dp(8), act.dp(8), act.dp(8), act.dp(8))
            contentDescription = "QR-Code der Visitenkarte"
        }
        val dlg = AlertDialog.Builder(act).setTitle(name).setView(img).setPositiveButton("Schließen", null).create()
        // Nur dieses Fenster hell schalten, damit Kameras den Code gut lesen
        dlg.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = 1f } }
        dlg.show()
    }

    private fun cancelWrite() {
        pendingWrite = null
        overwriteAllowed = false
        writeBtn.text = "Auf Tag schreiben …"
        if (adapter0?.isEnabled == true) status.text = "Bereit: Tag an die Geräterückseite (Akkudeckel oben Mitte) halten."
    }

    @SuppressLint("ResourceType") // feste RadioButton-IDs (1/2/3) mit Absicht in lokaler RadioGroup
    private fun showWriteDialog() {
        val group = RadioGroup(act).apply { orientation = RadioGroup.HORIZONTAL }
        val rText = RadioButton(act).apply { text = "Text"; id = 1 }
        val rUrl = RadioButton(act).apply { text = "Link"; id = 2 }
        group.addView(rText)
        val rPost = RadioButton(act).apply { text = "Postkarte"; id = 3 }
        group.addView(rUrl)
        group.addView(rPost)
        group.check(2)
        val sender = EditText(act).apply { hint = "Absender (optional)"; visibility = View.GONE }
        val input = EditText(act).apply { hint = "z. B. https://beispiel.de/licht" }
        val counter = TextView(act).apply { textSize = 12f; setTextColor(Pal.hint) }
        fun dateStr() = java.text.SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(java.util.Date())
        fun buildMsg(id: Int): NdefMessage {
            val str = input.text.toString().trim()
            return when (id) {
                2 -> NdefMessage(NdefRecord.createUri(WriteUtil.normalizeUrl(str)))
                3 -> NdefMessage(NdefRecord.createTextRecord("de", WriteUtil.postcardText(sender.text.toString(), str, dateStr())))
                else -> NdefMessage(NdefRecord.createTextRecord(null, str))
            }
        }
        fun updateCounter() {
            counter.text = try {
                val n = buildMsg(group.checkedRadioButtonId).byteArrayLength
                "$n Byte (passt auf NTAG213 ab ca. 137, NTAG215 ca. 492, NTAG216 ca. 868 Byte)"
            } catch (_: Exception) { "" }
        }
        val watcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) = updateCounter()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        input.addTextChangedListener(watcher)
        sender.addTextChangedListener(watcher)
        group.setOnCheckedChangeListener { _, id ->
            sender.visibility = if (id == 3) View.VISIBLE else View.GONE
            input.hint = when (id) { 2 -> "z. B. https://beispiel.de/licht"; 3 -> "Nachricht (Datum wird automatisch eingetragen)"; else -> "Text" }
            updateCounter()
        }
        val over = CheckBox(act).apply { text = "Vorhandene Daten überschreiben" }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(20), act.dp(12), act.dp(20), 0)
            addView(group)
            addView(sender)
            addView(input)
            addView(counter)
            addView(over)
        }
        AlertDialog.Builder(act)
            .setTitle("Auf Tag schreiben")
            .setView(box)
            .setPositiveButton("Bereit") { _, _ ->
                val str = input.text.toString().trim()
                if (str.isEmpty()) {
                    Toast.makeText(act, "Bitte etwas eingeben", Toast.LENGTH_SHORT).show()
                } else try {
                    val msg = buildMsg(group.checkedRadioButtonId)
                    startWrite(msg, over.isChecked)
                } catch (e: Exception) {
                    Toast.makeText(act, "Ungültige Eingabe: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    /** Schreibt msg auf den Tag. Gibt (fertig, Meldung) zurück. Formatiert nur NTAG/Ultralight, nie z. B. MIFARE Classic. */
    private fun tryWrite(tag: Tag, msg: NdefMessage, overwrite: Boolean): Pair<Boolean, String> {
        val size = msg.byteArrayLength
        val ndef = Ndef.get(tag)
        val fmt = NdefFormatable.get(tag)
        try {
            if (ndef != null) {
                ndef.connect()
                if (!ndef.isWritable) return Pair(false, "abgebrochen: Tag ist schreibgeschützt")
                if (size > ndef.maxSize) return Pair(false, "abgebrochen: Nachricht ($size Byte) größer als der Tag (${ndef.maxSize} Byte)")
                val old = ndef.ndefMessage
                val hasData = old != null && old.records.any { it.tnf != NdefRecord.TNF_EMPTY || it.payload.isNotEmpty() }
                if (hasData && !overwrite) {
                    return Pair(false, "abgebrochen: Tag enthält schon Daten. Zum Überschreiben das Häkchen im Dialog setzen.")
                }
                ndef.writeNdefMessage(msg)
                val back = ndef.ndefMessage
                return if (back != null && back.toByteArray().contentEquals(msg.toByteArray()))
                    Pair(true, "OK, $size Byte geschrieben und zurückgelesen")
                else Pair(true, "WARNUNG: geschrieben, aber das Zurücklesen weicht ab")
            }
            if (fmt != null) {
                if (MifareUltralight.get(tag) == null) {
                    return Pair(false, "abgebrochen: Formatieren nur für NTAG/Ultralight erlaubt, sonst könnten Daten zerstört werden")
                }
                fmt.connect()
                fmt.format(msg)
                return Pair(true, "OK, Tag formatiert und $size Byte geschrieben")
            }
            return Pair(false, "abgebrochen: Tag unterstützt kein NDEF (z. B. Bankkarte), hier lässt sich nichts schreiben")
        } catch (e: Exception) {
            return Pair(false, "Fehler: ${e.javaClass.simpleName} ${e.message ?: ""}. Tag ruhig halten und noch einmal auflegen.")
        } finally {
            try { ndef?.close() } catch (_: Exception) {}
            try { fmt?.close() } catch (_: Exception) {}
        }
    }

    private val detailScroll = ScrollView(act).apply { addView(detail) }
    private val historyBox = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(act).apply {
            text = "Verlauf (antippen zeigt Details)"
            textSize = 12f
            setPadding(act.dp(12), act.dp(4), act.dp(12), act.dp(2))
        })
        addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    private val body = LinearLayout(act).apply {
        addView(detailScroll)
        addView(historyBox)
    }
    private var landscape: Boolean? = null

    /** Hochformat: Details über dem Verlauf. Querformat: nebeneinander. */
    private fun applyOrientation(land: Boolean) {
        if (landscape == land) return
        landscape = land
        status.setLandscapeCollapse(land)
        if (land) {
            body.orientation = LinearLayout.HORIZONTAL
            detailScroll.layoutParams = LinearLayout.LayoutParams(0, -1, 3f)
            historyBox.layoutParams = LinearLayout.LayoutParams(0, -1, 2f)
        } else {
            body.orientation = LinearLayout.VERTICAL
            detailScroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 3f)
            historyBox.layoutParams = LinearLayout.LayoutParams(-1, 0, 2f)
        }
    }

    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(settingsBtn)
        addView(LinearLayout(act).apply {
            addView(writeBtn, LinearLayout.LayoutParams(0, -2, 1f))
            addView(cardBtn, LinearLayout.LayoutParams(0, -2, 1f))
        })
        addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> applyOrientation((r - l) > (b - t)) }
    }

    init {
        applyOrientation(act.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    }

    private var lastBtName: String? = null

    private val history = ArrayList<Entry>()
    private val webRows = ArrayList<Live.NfcRow>()
    private val historyFile = java.io.File(act.filesDir, "nfc_history.json")

    private fun loadHistory() {
        try {
            if (!historyFile.exists()) return
            val arr = org.json.JSONArray(historyFile.readText(Charsets.UTF_8))
            for (i in 0 until minOf(arr.length(), 200)) {
                val o = arr.getJSONObject(i)
                history.add(Entry(o.getLong("t"), o.getString("u"), o.getString("y"), o.getString("d")))
            }
            adapter.items = ArrayList(history)
        } catch (_: Exception) {
            // defekte Datei ignorieren, Verlauf beginnt leer
        }
    }

    private fun saveHistory() {
        try {
            val arr = org.json.JSONArray()
            history.forEach { e ->
                arr.put(org.json.JSONObject().put("t", e.time).put("u", e.uid).put("y", e.type).put("d", e.details))
            }
            val tmp = java.io.File(act.filesDir, "nfc_history.json.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            tmp.renameTo(historyFile)
        } catch (_: Exception) {
        }
    }

    fun clearHistory() {
        history.clear()
        webRows.clear()
        Live.setNfc(webRows)
        adapter.items = ArrayList(history)
        detail.text = detailHint
        historyFile.delete()
    }

    init { loadHistory() }
    private var readerOn = false

    override fun setActive(resumed: Boolean, selected: Boolean) {
        val a = adapter0
        if (a == null) {
            status.text = "Dieses Gerät hat keinen NFC-Chip."
            return
        }
        if (!a.isEnabled) {
            status.text = "NFC ist ausgeschaltet."
            settingsBtn.visibility = View.VISIBLE
        } else {
            settingsBtn.visibility = View.GONE
            if (pendingWrite == null) status.text = "Bereit: Tag an die Geräterückseite (Akkudeckel oben Mitte) halten."
        }
        if (!(resumed && selected)) cancelWrite()
        val want = resumed && selected && a.isEnabled
        if (want && !readerOn) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
            try {
                a.enableReaderMode(act, { tag -> onTag(tag) }, flags, null)
                readerOn = true
            } catch (e: Exception) {
                status.text = "Reader-Modus fehlgeschlagen: ${e.message}"
            }
        } else if (!want && readerOn) {
            try { a.disableReaderMode(act) } catch (_: Exception) {}
            readerOn = false
        }
    }

    /** Läuft im Binder-Thread, Tag-I/O ist dort erlaubt. */
    private fun onTag(tag: Tag) {
        val text = StringBuilder()
        lastBtName = null
        var writeLine: String? = null
        var writeDone = false
        pendingWrite?.let { pm ->
            val r = tryWrite(tag, pm, overwriteAllowed)
            writeLine = r.second
            writeDone = r.first
            if (r.first) pendingWrite = null
        }
        writeLine?.let { text.append("SCHREIBEN:   $it\n\n") }
        val uid = tag.id.toHex(":")
        val typeLine = StringBuilder()
        var ndefSum = "nicht unterstützt"
        val techs = tag.techList.map { it.substringAfterLast('.') }
        text.append("UID:        $uid  (${tag.id.size} Byte)\n")
        text.append("Technik:    ${techs.joinToString(", ")}\n")

        // Typ bestimmen
        var guess = "Unbekannt"
        try {
            val mc = MifareClassic.get(tag)
            val mu = MifareUltralight.get(tag)
            val iso = IsoDep.get(tag)
            when {
                mc != null -> {
                    val kind = when (mc.type) {
                        MifareClassic.TYPE_CLASSIC -> "Classic"
                        MifareClassic.TYPE_PLUS -> "Plus"
                        MifareClassic.TYPE_PRO -> "Pro"
                        else -> "?"
                    }
                    guess = "MIFARE $kind ${mc.size} Byte"
                    text.append("MIFARE:     $kind, ${mc.size} Byte, ${mc.sectorCount} Sektoren, ${mc.blockCount} Blöcke\n")
                }
                mu != null -> guess = if (mu.type == MifareUltralight.TYPE_ULTRALIGHT_C) "MIFARE Ultralight C" else "MIFARE Ultralight / NTAG"
                iso != null -> guess = "ISO 14443-4 (z. B. DESFire, Ausweis, Bezahlkarte)"
                NfcV.get(tag) != null -> guess = "ISO 15693 (Vicinity)"
                NfcF.get(tag) != null -> guess = "FeliCa"
                NfcB.get(tag) != null -> guess = "ISO 14443-B"
                NfcA.get(tag) != null -> guess = "ISO 14443-A"
            }
        } catch (_: Exception) {
        }

        NfcA.get(tag)?.let {
            text.append("ATQA:       ${it.atqa.toHex(" ")}   SAK: 0x${String.format(Locale.US, "%02X", it.sak.toInt() and 0xFF)}\n")
        }
        IsoDep.get(tag)?.let {
            text.append("ISO-DEP:    Hist.-Bytes ${it.historicalBytes?.toHex(" ") ?: "-"}  HiLayer ${it.hiLayerResponse?.toHex(" ") ?: "-"}\n")
        }
        NfcB.get(tag)?.let {
            text.append("NFC-B:      AppData ${it.applicationData.toHex(" ")}  ProtInfo ${it.protocolInfo.toHex(" ")}\n")
        }
        NfcF.get(tag)?.let {
            text.append("FeliCa:     SystemCode ${it.systemCode.toHex(" ")}  Manufacturer ${it.manufacturer.toHex(" ")}\n")
        }
        NfcV.get(tag)?.let {
            text.append("ISO 15693:  DSFID ${it.dsfId}  Flags ${it.responseFlags}\n")
        }

        // NDEF
        text.append("\n")
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            text.append("NDEF:       ${ndef.type}\n")
            text.append("            ${if (ndef.isWritable) "beschreibbar" else "schreibgeschützt"}, max ${ndef.maxSize} Byte\n")
            ndefSum = "${ndef.type.substringAfterLast('.')}, ${if (ndef.isWritable) "beschreibbar" else "schreibgeschützt"}, max ${ndef.maxSize} Byte"
            try {
                ndef.connect()
                val msg = ndef.ndefMessage
                if (msg == null || msg.records.isEmpty()) {
                    text.append("            (leer)\n")
                } else {
                    text.append("            ${msg.records.size} Record(s), ${msg.byteArrayLength} Byte\n")
                    ndefSum += ", ${msg.records.size} Record(s), ${msg.byteArrayLength} Byte"
                    appendRecords(text, msg, 0)
                }
            } catch (e: Exception) {
                text.append("            NDEF-Lesen fehlgeschlagen: ${e.javaClass.simpleName} ${e.message ?: ""}\n")
            } finally {
                try { ndef.close() } catch (_: Exception) {}
            }
        } else if (NdefFormatable.get(tag) != null) {
            text.append("NDEF:       nicht formatiert (aber formatierbar)\n")
            ndefSum = "nicht formatiert (formatierbar)"
        } else {
            text.append("NDEF:       nicht unterstützt\n")
        }

        // NTAG/Ultralight genauer bestimmen (GET_VERSION), zuletzt, weil Fehler den Tag-Zustand stören können
        if (MifareUltralight.get(tag) != null) {
            nfcAVersion(tag)?.let { v ->
                text.append("Version:    ${v.first}\n")
                guess = v.second
            }
        }

        text.append("\nEIGNUNG\n")
        TagSuitability.evaluate(
            tag.id, ndef?.isWritable, ndef?.maxSize ?: 0,
            NdefFormatable.get(tag) != null, MifareUltralight.get(tag) != null
        ).forEach { text.append("  ").append(it).append("\n") }

        if (ndef != null && ndef.type.endsWith("type3") && NfcF.get(tag) != null) guess = "NFC Forum Type 3 (FeliCa)"
        typeLine.append(guess)
        lastBtName?.let { typeLine.append("  |  Bluetooth: ").append(it) }
        val entry = Entry(System.currentTimeMillis(), uid, typeLine.toString(), text.toString())
        act.runOnUiThread {
            history.add(0, entry)
            // Web-Ansicht: UID nur gekürzt (letztes Byte), NDEF-Inhalt nie
            val shortUid = (0 until tag.id.size - 1).joinToString(":") { "••" } + (if (tag.id.size > 1) ":" else "") + uid.takeLast(2)
            webRows.add(0, Live.NfcRow(entry.time, guess, shortUid, techs.joinToString(", "), ndefSum))
            while (webRows.size > 20) webRows.removeAt(webRows.size - 1)
            Live.setNfc(webRows)
            if (history.size > 200) history.removeAt(history.size - 1)
            adapter.items = ArrayList(history)
            saveHistory()
            detail.text = "$guess\n\n${entry.details}"
            if (writeLine != null) {
                status.text = "Schreiben ${if (writeDone) "erledigt" else "nicht erfolgt"}: $writeLine"
                if (writeDone) cancelWrite()
            } else {
                status.text = "Tag gelesen um ${fmtTime(entry.time)}"
            }
        }
    }

    private fun nfcAVersion(tag: Tag): Pair<String, String>? {
        val a = NfcA.get(tag) ?: return null
        return try {
            a.connect()
            val r = a.transceive(byteArrayOf(0x60))
            if (r.size < 8) return null
            val vendor = r[1].toInt() and 0xFF
            val type = r[2].toInt() and 0xFF
            val size = r[6].toInt() and 0xFF
            val name = when {
                vendor == 0x04 && type == 0x04 -> when (size) {
                    0x0F -> "NTAG213 (144 Byte)"
                    0x11 -> "NTAG215 (504 Byte)"
                    0x13 -> "NTAG216 (888 Byte)"
                    else -> "NTAG (Größencode 0x${String.format(Locale.US, "%02X", size)})"
                }
                vendor == 0x04 && type == 0x03 -> when (size) {
                    0x0B -> "MIFARE Ultralight EV1 (MF0UL11)"
                    0x0E -> "MIFARE Ultralight EV1 (MF0UL21)"
                    else -> "MIFARE Ultralight EV1"
                }
                else -> "Unbekannt (Hersteller 0x${String.format(Locale.US, "%02X", vendor)})"
            }
            Pair(r.toHex(" "), name)
        } catch (e: Exception) {
            null
        } finally {
            try { a.close() } catch (_: Exception) {}
        }
    }

    private fun appendRecords(sb: StringBuilder, msg: NdefMessage, depth: Int) {
        val pad = "  ".repeat(depth + 1) + "    "
        msg.records.forEachIndexed { i, r ->
            sb.append(pad).append("#${i + 1} ${tnfName(r.tnf)}  Typ: ${typeName(r)}\n")
            val tnf = r.tnf
            val type = r.type
            try {
                when {
                    tnf == NdefRecord.TNF_WELL_KNOWN && type.contentEquals(NdefRecord.RTD_TEXT) -> {
                        val p = r.payload
                        val utf16 = (p[0].toInt() and 0x80) != 0
                        val langLen = p[0].toInt() and 0x3F
                        val lang = String(p, 1, langLen, Charsets.US_ASCII)
                        val cs = if (utf16) Charsets.UTF_16 else Charsets.UTF_8
                        val txt = String(p, 1 + langLen, p.size - 1 - langLen, cs).replace("\n", "\n$pad       ")
                        sb.append(pad).append("   Text [$lang]: $txt\n")
                    }
                    tnf == NdefRecord.TNF_WELL_KNOWN && type.contentEquals(NdefRecord.RTD_URI) -> {
                        val u: Uri? = r.toUri()
                        sb.append(pad).append("   URI: ${u ?: "?"}\n")
                    }
                    tnf == NdefRecord.TNF_WELL_KNOWN && type.contentEquals(NdefRecord.RTD_SMART_POSTER) && depth < 3 -> {
                        appendRecords(sb, NdefMessage(r.payload), depth + 1)
                    }
                    tnf == NdefRecord.TNF_MIME_MEDIA && String(type, Charsets.US_ASCII) == "application/vnd.bluetooth.ep.oob" -> {
                        val bt = BtOobParser.parse(r.payload)
                        if (bt == null) {
                            sb.append(pad).append("   Bluetooth-Handover (nicht dekodierbar, ${r.payload.size} Byte)\n")
                        } else {
                            lastBtName = bt.name ?: bt.mac
                            sb.append(pad).append("   Bluetooth-Pairing (Handover)\n")
                            bt.lines().forEach { sb.append(pad).append("   ").append(it).append("\n") }
                        }
                    }
                    tnf == NdefRecord.TNF_MIME_MEDIA -> {
                        val mime = String(type, Charsets.US_ASCII)
                        sb.append(pad).append("   MIME: $mime, ${r.payload.size} Byte\n")
                        if (mime.startsWith("text/") || mime == "application/json") {
                            sb.append(pad).append("   ${String(r.payload, Charset.forName("UTF-8")).take(300)}\n")
                        } else {
                            sb.append(pad).append("   ${r.payload.take(48).toByteArray().toHex(" ")}\n")
                        }
                    }
                    else -> {
                        sb.append(pad).append("   ${r.payload.size} Byte: ${r.payload.take(48).toByteArray().toHex(" ")}\n")
                    }
                }
            } catch (e: Exception) {
                sb.append(pad).append("   (Record nicht dekodierbar: ${e.javaClass.simpleName})\n")
            }
        }
    }

    private fun tnfName(t: Short): String = when (t) {
        NdefRecord.TNF_EMPTY -> "Empty"
        NdefRecord.TNF_WELL_KNOWN -> "Well-Known"
        NdefRecord.TNF_MIME_MEDIA -> "MIME"
        NdefRecord.TNF_ABSOLUTE_URI -> "Absolute-URI"
        NdefRecord.TNF_EXTERNAL_TYPE -> "External"
        NdefRecord.TNF_UNKNOWN -> "Unknown"
        NdefRecord.TNF_UNCHANGED -> "Unchanged"
        else -> "TNF $t"
    }

    private fun typeName(r: NdefRecord): String {
        val t = r.type
        if (t.isEmpty()) return "-"
        return when {
            t.contentEquals(NdefRecord.RTD_TEXT) -> "T (Text)"
            t.contentEquals(NdefRecord.RTD_URI) -> "U (URI)"
            t.contentEquals(NdefRecord.RTD_SMART_POSTER) -> "Sp (Smart Poster)"
            else -> String(t, Charsets.US_ASCII)
        }
    }
}
