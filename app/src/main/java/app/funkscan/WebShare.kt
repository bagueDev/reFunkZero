package app.funkscan

import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Kleiner, rein lesender Webserver für die Web-Ansicht im Heim-WLAN (HTTP, kein HTTPS).
 * Nur mit Zugangscode in der Adresse erreichbar; aus, bis der Nutzer ihn einschaltet.
 * Lauscht nur auf der WLAN-/Hotspot-Adresse, nicht im Mobilfunk. Grenzen für Anfragen: siehe [WebGuard].
 */
object WebShare {
    /** Der laufende Server; nach stop() beendet sich seine Schleife, auch wenn sofort neu gestartet wird. */
    private class Run { @Volatile var socket: ServerSocket? = null }

    private const val CHECK_MS = 3000
    private const val MAX_REQUEST_MS = 10_000L

    @Volatile private var run: Run? = null
    @Volatile var token: String = ""
        private set
    @Volatile var port: Int = 0
        private set
    /** Adresse, auf der gerade gelauscht wird; null, solange kein WLAN da ist. */
    @Volatile private var boundIp: String? = null
    private fun daemon(r: Runnable) = Thread(r).apply { isDaemon = true }
    private val pool = ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS, ArrayBlockingQueue(16), { r -> daemon(r) }).apply { allowCoreThreadTimeOut(true) }
    private val watchdog = Executors.newSingleThreadScheduledExecutor { r -> daemon(r) }
    private val slots = WebGuard.Slots(5)
    private val lockout = WebGuard.Lockout()

    val running get() = run != null

    /** Startet den Server. Ergebnis: null, wenn er läuft, sonst der Grund. */
    fun start(): String? {
        if (running) return null
        val ip = lanAddress() ?: return "Kein WLAN gefunden. Erst mit dem WLAN verbinden oder den Hotspot einschalten."
        val chars = "abcdefghjkmnpqrstuvwxyz23456789" // ohne leicht verwechselbare Zeichen
        val rnd = SecureRandom()
        token = (1..8).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        lockout.clear()
        val s = open(ip) ?: return "Server konnte nicht starten (Port belegt)."
        val r = Run().apply { socket = s }
        run = r
        Live.on = true
        daemon { acceptLoop(r) }.apply { name = "webshare" }.start()
        return null
    }

    fun stop() {
        val r = run
        run = null
        Live.on = false
        Live.shareNet = false
        Live.shareCam = false
        Live.clearAll()
        try { r?.socket?.close() } catch (_: Exception) {}
        boundIp = null
    }

    /** Private IPv4-Adresse im WLAN, Hotspot oder Kabelnetz, sonst null. Mobilfunk und VPN zählen nicht. */
    private fun lanAddress(): InetAddress? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && WebGuard.isLanInterface(it.name) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
    } catch (_: Exception) { null }

    fun url(): String? = boundIp?.let { "http://$it:$port/?t=$token" }

    /** Bindet an genau diese Adresse, möglichst an den bisherigen Port. */
    private fun open(ip: InetAddress): ServerSocket? {
        for (p in (listOf(port) + (8080..8090)).filter { it != 0 }.distinct()) {
            val s = ServerSocket()
            try {
                s.reuseAddress = true
                s.bind(InetSocketAddress(ip, p))
                s.soTimeout = CHECK_MS
                port = p
                boundIp = ip.hostAddress
                return s
            } catch (_: Exception) {
                try { s.close() } catch (_: Exception) {}
            }
        }
        return null
    }

    private fun acceptLoop(r: Run) {
        var checked = System.nanoTime()
        while (run === r) {
            val s = r.socket
            if (s == null) {
                try { Thread.sleep(CHECK_MS.toLong()) } catch (_: InterruptedException) { return }
            } else {
                try {
                    accept(s.accept())
                } catch (_: SocketTimeoutException) {
                } catch (_: Exception) {
                    if (run !== r) return
                    try { Thread.sleep(200) } catch (_: InterruptedException) { return } // z. B. zu viele offene Dateien
                }
            }
            if (System.nanoTime() - checked >= CHECK_MS * 1_000_000L) {
                checked = System.nanoTime()
                followAddress(r)
            }
        }
    }

    /** WLAN gewechselt oder neue Adresse bekommen: alten Socket schließen, an die neue Adresse binden. Der Code bleibt. */
    private fun followAddress(r: Run) {
        val ip = lanAddress()
        if (r.socket != null && ip?.hostAddress == boundIp) return
        try { r.socket?.close() } catch (_: Exception) {}
        r.socket = null
        if (run !== r) return
        boundIp = null
        val s = ip?.let { open(it) } ?: return
        r.socket = s
        if (run !== r) { // inzwischen ausgeschaltet
            try { s.close() } catch (_: Exception) {}
            if (run == null) boundIp = null
        }
    }

    private fun accept(c: Socket) {
        val host = c.inetAddress?.hostAddress ?: ""
        if (!slots.take(host)) { try { c.close() } catch (_: Exception) {}; return }
        try {
            pool.execute { try { handle(c, host) } finally { slots.release(host) } }
        } catch (_: RejectedExecutionException) {
            slots.release(host)
            try { c.close() } catch (_: Exception) {}
        }
    }

    private fun handle(c: Socket, host: String) {
        // Gesamtzeit begrenzen: soTimeout gilt nur je Lesevorgang, und beim Senden gar nicht.
        val kill = watchdog.schedule({ try { c.close() } catch (_: Exception) {} }, MAX_REQUEST_MS, TimeUnit.MILLISECONDS)
        try {
            c.use {
                c.soTimeout = 3000
                val out = c.getOutputStream()
                val line = WebGuard.readRequestLine(c.getInputStream().buffered())
                if (line == null) { reply(out, 400, "text/plain", "Ungueltige Anfrage"); return }
                val parts = line.split(' ')
                val method = parts.getOrNull(0) ?: ""
                val target = parts.getOrNull(1) ?: "/"
                val path = target.substringBefore('?')
                val query = target.substringAfter('?', "")
                val given = query.split('&').firstOrNull { it.startsWith("t=") }?.substring(2) ?: ""
                val now = System.nanoTime() / 1_000_000
                when {
                    method != "GET" -> reply(out, 405, "text/plain", "Nur GET")
                    lockout.locked(host, now) -> reply(out, 429, "text/plain; charset=utf-8", "Zu viele falsche Codes. Eine Minute warten.")
                    !same(given, token) -> {
                        lockout.wrong(host, given, now)
                        reply(out, 403, "text/plain; charset=utf-8", "Zugangscode fehlt oder falsch. Adresse in der App unter Menü > Web-Ansicht ablesen.")
                    }
                    path == "/" -> reply(out, 200, "text/html; charset=utf-8", PAGE)
                    path == "/api" -> reply(out, 200, "application/json; charset=utf-8", Live.json())
                    path == "/cam" -> {
                        val img = if (Live.shareCam) Live.camJpeg else null
                        if (img == null) reply(out, 404, "text/plain", "Kein Kamerabild")
                        else replyBytes(out, 200, "image/jpeg", img)
                    }
                    else -> reply(out, 404, "text/plain", "Nicht gefunden")
                }
            }
        } catch (_: Exception) {
        } finally {
            kill.cancel(false)
        }
    }

    private fun same(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var d = 0
        for (i in a.indices) d = d or (a[i].code xor b[i].code)
        return d == 0
    }

    private fun reply(out: java.io.OutputStream, code: Int, type: String, body: String) = replyBytes(out, code, type, body.toByteArray(Charsets.UTF_8))

    private fun replyBytes(out: java.io.OutputStream, code: Int, type: String, bytes: ByteArray) {
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Fehler"}\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\n" +
            "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self'; " +
            "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private val PAGE = """<!DOCTYPE html>
<html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>reFunkZero Web-Ansicht</title>
<style>
body{margin:0;background:#10201d;color:#e6f2ef;font-family:system-ui,sans-serif}
header{background:#00695C;padding:12px 18px;display:flex;justify-content:space-between;align-items:baseline}
h1{margin:0;font-size:20px}#st{font-size:13px;opacity:.85}
main{display:grid;grid-template-columns:repeat(auto-fit,minmax(420px,1fr));gap:14px;padding:14px}
.card{background:#17302b;border-radius:10px;padding:12px 14px}
.card h2{margin:0 0 8px;font-size:15px;color:#7fd6c8;cursor:pointer;user-select:none}.card h2:before{content:"\25BE\00a0"}
.card[data-c="1"]{align-self:start}.card[data-c="1"]>*:not(h2){display:none}.card[data-c="1"] h2{margin-bottom:0}.card[data-c="1"] h2:before{content:"\25B8\00a0"}
canvas{width:100%;height:auto;background:#0c1a17;border-radius:6px;display:block}
.big{font-size:34px;font-weight:600}.sub{opacity:.75;font-size:13px}
table{width:100%;border-collapse:collapse;font-size:13px}td{padding:3px 6px;border-bottom:1px solid #244039}
.dl{float:right;background:#00695C;color:#fff;border:0;border-radius:6px;padding:4px 10px;font-size:12px;cursor:pointer}.dl:hover{background:#00897B}
.scr{max-height:280px;overflow:auto}.old{opacity:.4}.hint{opacity:.6;font-size:12px;margin-top:6px}
</style></head><body>
<header><h1>reFunkZero · Web-Ansicht</h1><span><button class="dl" style="float:none;margin-right:8px" onclick="foldAll(1)">Alle zuklappen</button><button class="dl" style="float:none;margin-right:8px" onclick="foldAll(0)">Alle aufklappen</button><button class="dl" style="float:none;margin-right:12px" onclick="saveAll()">Alles als JSON speichern</button><span id="st">verbinde …</span></span></header>
<main>
<section class="card" id="cw"><h2>WLAN<button class="dl" onclick="csv('wifi')">CSV speichern</button></h2><canvas id="wifi" width="800" height="400"></canvas><div class="hint" id="wl"></div><div class="scr"><table id="wt"></table></div></section>
<section class="card" id="cg"><h2>GPS-Satelliten<button class="dl" onclick="csv('gps')">CSV speichern</button></h2><canvas id="sky" width="440" height="440" style="max-width:440px"></canvas><div class="sub" id="gt"></div></section>
<section class="card" id="cm"><h2>Magnetfeld<button class="dl" onclick="csv('mag')">CSV speichern</button></h2><div class="big" id="mv">–</div><div class="sub" id="ml"></div><canvas id="mag" width="800" height="300"></canvas></section>
<section class="card" id="ca"><h2>Höhe und Luftdruck<button class="dl" onclick="csv('alt')">CSV speichern</button></h2><div class="big" id="av">–</div><div class="sub" id="al"></div><canvas id="altc" width="800" height="300"></canvas><div class="hint">Höhe relativ zum Start; auf dem Handy Sensor &gt; Höhe öffnen. „Nullen“ dort setzt den Startpunkt neu.</div></section>
<section class="card" id="cs"><h2>Schall<button class="dl" onclick="csv('sound')">CSV speichern</button></h2><div class="big" id="sv">–</div><div class="sub" id="sl"></div><canvas id="snd" width="800" height="240"></canvas><canvas id="fq" width="800" height="300" style="margin-top:8px"></canvas><div class="hint">Frequenzbild: links tief, rechts hoch (0 bis 22 kHz), Linie = stärkster Ton</div><canvas id="spg" width="480" height="160" style="margin-top:8px"></canvas><div class="hint">Spektrogramm 0 bis 22 kHz (links tief, rechts hoch), neueste Zeile unten</div></section>
<section class="card" id="cb"><h2>Bluetooth (BLE)<button class="dl" onclick="csv('ble')">CSV speichern</button></h2><div class="sub" id="bt"></div><canvas id="radar" width="560" height="560" style="max-width:560px;margin:8px auto"></canvas><div class="hint" id="rh"></div><table id="bl"></table><div class="hint">Nur Name, Signalstärke und Tracker-Treffer, keine Geräteadressen</div></section>
<section class="card" id="cc"><h2>Mobilfunk<button class="dl" onclick="csv('cell')">CSV speichern</button></h2><div class="big" id="cv">–</div><div class="sub" id="cl"></div><canvas id="cellc" width="800" height="300"></canvas><table id="ct"></table><div class="hint">Keine Zell-Kennungen, nur Technik und Signal</div></section>
<section class="card" id="cf"><h2>NFC<button class="dl" onclick="csv('nfc')">CSV speichern</button></h2><div class="sub" id="fl"></div><div class="scr"><table id="ft"></table></div><div class="hint">Nur Tags, die auf dem Handy im NFC-Tab gelesen wurden, solange die Web-Ansicht an ist. UID gekürzt, kein NDEF-Inhalt.</div></section>
<section class="card" id="cdv"><h2>Gerät (Akku, Speicher, Takt)<button class="dl" onclick="csv('device')">CSV speichern</button></h2><div class="big" id="dv">–</div><div class="sub" id="dl3"></div><canvas id="devc" width="800" height="240"></canvas><div class="hint">Verlauf des Ladestroms bzw. Stromflusses in mA (letzte 3 Minuten)</div><table id="dt2"></table><div class="hint">Auf dem Handy den Tab Gerät öffnen. Keine Seriennummern oder Kennungen.</div></section>
<section class="card" id="ctu"><h2>Stimmgerät<button class="dl" onclick="csv('tuner')">CSV speichern</button></h2><div class="big" id="tv">–</div><div class="sub" id="tl"></div><canvas id="tunc" width="800" height="240"></canvas><div class="hint">Abweichung in Cent (0 = gestimmt, Minus = zu tief). Auf dem Handy Sensor &gt; Stimme öffnen. Das Mikrofon wird nur ausgewertet, nichts aufgenommen.</div></section>
<section class="card" id="cmo"><h2>Bewegungszähler<button class="dl" onclick="csv('motion')">CSV speichern</button></h2><div class="big" id="mo">–</div><div class="sub" id="mol"></div><canvas id="moc" width="800" height="240"></canvas><div class="hint">Bewegungen je Stunde (links 24 h her, rechts jetzt)</div><div class="scr"><table id="mot"></table></div><div class="hint">Auf dem Handy Sensor &gt; Bewegung öffnen und das Handy auf die Stelle richten (z. B. Futterplatz). Es werden nur Zahlen und Zeiten übertragen, nie Bilder.</div></section>
<section class="card" id="ck"><h2>Kamera (Live-Bild)</h2><canvas id="camc" width="640" height="480" style="display:none"></canvas><div class="sub" id="kl"></div><div class="hint">Bild des Handys aus der IR-Kamera-Ansicht (Sensor &gt; IR), unverschlüsselt im WLAN. Es wird nichts gespeichert. Helle Punkte (IR-LEDs) erscheinen hier weiß.</div></section>
<section class="card" id="cn"><h2>Netz-Verbindungen<button class="dl" onclick="csv('net')">CSV speichern</button></h2><div class="sub" id="nl"></div><div class="scr"><table id="nt"></table></div></section>
<section class="card" id="cd"><h2>DNS-Log (Namensanfragen)<button class="dl" onclick="csv('dns')">CSV speichern</button></h2><div class="sub" id="dl2"></div><div class="scr"><table id="dt"></table></div></section>
</main>
<script>
var T=location.search;
function fresh(o,now){return o&&now-o.at<6000}
function line(id,arr,lo,hi,col){var c=document.getElementById(id),g=c.getContext('2d'),w=c.width,h=c.height;g.clearRect(0,0,w,h);
 g.strokeStyle='#244039';g.fillStyle='#8fb5ae';g.font='22px sans-serif';
 for(var i=0;i<=4;i++){var y=h-(h-20)*i/4-10;g.beginPath();g.moveTo(52,y);g.lineTo(w,y);g.stroke();var lv=lo+(hi-lo)*i/4;g.fillText((hi-lo)<8?lv.toFixed(1).replace('.',','):Math.round(lv),2,y+6)}
 if(!arr||arr.length<2)return;g.strokeStyle=col;g.lineWidth=2.5;g.beginPath();
 arr.forEach(function(v,i){var x=52+(w-52)*i/(arr.length-1),y=h-10-(h-20)*(Math.min(hi,Math.max(lo,v))-lo)/(hi-lo);i?g.lineTo(x,y):g.moveTo(x,y)});g.stroke()}
function wifi(d,now){var c=document.getElementById('wifi'),g=c.getContext('2d'),w=c.width,h=c.height;g.clearRect(0,0,w,h);
 var ok=fresh(d,now);document.getElementById('cw').className='card'+(ok?'':' old');if(!d)return;
 var n=d.nets.slice().sort(function(a,b){return b.l-a.l}).slice(0,12),bw=(w-20)/Math.max(n.length,1);
 g.font='20px sans-serif';n.forEach(function(x,i){var bh=(h-130)*Math.max(0,Math.min(1,(x.l+100)/70));
 g.fillStyle=x.l>-60?'#43a047':x.l>-75?'#fb8c00':'#e53935';g.fillRect(10+i*bw,h-78-bh,bw-8,bh);
 g.fillStyle='#e6f2ef';g.save();g.translate(10+i*bw+bw/2-8,h-70);g.rotate(Math.PI/4);g.fillText((x.s||'(versteckt)').slice(0,12),0,0);g.restore();
 g.fillText(x.l,10+i*bw+2,h-84-bh)});
 document.getElementById('wl').textContent=d.nets.length+' Netze, Balken = Signalstärke in dBm (höher = näher)';
 document.getElementById('wt').innerHTML='<tr><td><b>Name</b></td><td><b>Frequenz</b></td><td><b>Kanal</b></td><td><b>Band</b></td><td><b>dBm</b></td></tr>'+d.nets.slice().sort(function(a,b){return b.l-a.l}).map(function(x){return '<tr><td>'+esc(x.s||'(versteckt)')+'</td><td>'+x.f+' MHz</td><td>'+x.c+'</td><td>'+(x.f<3000?'2,4 GHz':'5 GHz')+'</td><td>'+x.l+'</td></tr>'}).join('')}
function sky(d,now){var c=document.getElementById('sky'),g=c.getContext('2d'),w=c.width,r=w/2-30;g.clearRect(0,0,w,w);
 g.strokeStyle='#244039';[1,2/3,1/3].forEach(function(k){g.beginPath();g.arc(w/2,w/2,r*k,0,7);g.stroke()});
 g.fillStyle='#8fb5ae';g.font='18px sans-serif';g.fillText('N',w/2-4,18);g.fillText('S',w/2-4,w-6);g.fillText('W',6,w/2+4);g.fillText('O',w-18,w/2+4);
 document.getElementById('cg').className='card'+(fresh(d,now)?'':' old');if(!d)return;
 d.sats.forEach(function(s){var rr=r*(90-s.e)/90,a=s.a*Math.PI/180,x=w/2+rr*Math.sin(a),y=w/2-rr*Math.cos(a);
 g.fillStyle=s.n>=30?'#43a047':s.n>=20?'#fb8c00':s.n>0?'#e53935':'#888';g.beginPath();g.arc(x,y,7,0,7);g.fill();
 if(s.u){g.strokeStyle='#fff';g.lineWidth=2;g.stroke();g.lineWidth=1}g.fillStyle='#e6f2ef';g.font='15px sans-serif';g.fillText(s.p,x+8,y-6)});
 document.getElementById('gt').textContent=d.view+' sichtbar, '+d.used+' im Fix'+(d.acc!=null?', Genauigkeit ±'+d.acc+' m':'')+(d.kmh!=null?', '+d.kmh+' km/h':'')+' (Position wird hier nicht angezeigt)'}
function mag(d,now){document.getElementById('cm').className='card'+(fresh(d,now)?'':' old');if(!d)return;
 document.getElementById('mv').textContent=d.v+' µT';document.getElementById('ml').textContent=d.level+' (Erdfeld normal: 25 bis 65)';
 var hi=Math.max(100,Math.max.apply(null,d.hist)*1.1);line('mag',d.hist,0,hi,'#4dd0e1')}
var spg=document.getElementById('spg').getContext('2d');
function snd(d,now){document.getElementById('cs').className='card'+(fresh(d,now)?'':' old');if(!d)return;
 document.getElementById('sv').textContent=d.db+' dB(A)';document.getElementById('sl').textContent=d.level+', stärkster Ton ca. '+d.peak+' Hz'+(d.cal?' (geeicht)':' (ungeeicht, ±5 bis 10 dB)');
 line('snd',d.hist,20,100,'#ffb74d');var cv=spg.canvas,w=cv.width,h=cv.height;spg.drawImage(cv,0,-2);
 var bw=w/d.spec.length;d.spec.forEach(function(v,i){var k=Math.max(0,Math.min(1,(v+110)/80));spg.fillStyle='hsl('+(240-240*k)+',90%,'+(8+45*k)+'%)';spg.fillRect(i*bw,h-2,bw+1,2)})}
function alt(d,now){document.getElementById('ca').className='card'+(fresh(d,now)?'':' old');if(!d)return;
 document.getElementById('av').textContent=(d.rel>=0?'+':'')+d.rel+' m';
 document.getElementById('al').textContent='Luftdruck '+d.hpa+' hPa, nach Normaldruck ca. '+d.norm+' m (wetterabhängig, ungenau)';
 var lo=Math.min.apply(null,d.hist),hi=Math.max.apply(null,d.hist);if(hi-lo<2){var m=(hi+lo)/2;lo=m-1;hi=m+1}line('altc',d.hist,lo,hi,'#81c784')}
function fq(d){var c=document.getElementById('fq'),g=c.getContext('2d'),w=c.width,h=c.height;g.clearRect(0,0,w,h);if(!d)return;
 var L=52,B=34,s=d.spec,n=s.length,pw=w-L,ph=h-B-10;g.strokeStyle='#244039';g.fillStyle='#8fb5ae';g.font='20px sans-serif';
 for(var i=0;i<=4;i++){var x=L+pw*i/4;g.beginPath();g.moveTo(x,10);g.lineTo(x,10+ph);g.stroke();g.textAlign=i==0?'left':i==4?'right':'center';g.fillText(['0','5,5','11','16,5','22 kHz'][i],x,h-8)}
 g.textAlign='left';[-100,-70,-40].forEach(function(v){var y=10+ph*(1-(v+110)/80);g.beginPath();g.moveTo(L,y);g.lineTo(w,y);g.stroke();g.fillText(v,2,y+6)});
 g.strokeStyle='#ffb74d';g.lineWidth=2.5;g.beginPath();s.forEach(function(v,i){var x=L+pw*(i+0.5)/n,y=10+ph*(1-Math.max(0,Math.min(1,(v+110)/80)));i?g.lineTo(x,y):g.moveTo(x,y)});g.stroke();g.lineWidth=1;
 if(d.peak>40){var px=L+pw*Math.min(1,d.peak/22050);g.strokeStyle='#e53935';g.beginPath();g.moveTo(px,10);g.lineTo(px,10+ph);g.stroke();g.fillStyle='#ff8a80';g.textAlign=px>w-140?'right':'left';g.fillText(Math.round(d.peak)+' Hz',px+(px>w-140?-6:6),30)}}
function dev(d,now){document.getElementById('cdv').className='card'+(fresh(d,now)?'':' old');if(!d){document.getElementById('dl3').textContent='Keine Daten: auf dem Handy den Tab Gerät öffnen';return}
 var c=function(x){return String(x).replace('.',',')};
 document.getElementById('dv').textContent=d.pct+' %  '+d.st;
 document.getElementById('dl3').textContent='Quelle: '+d.plug+(d.ma!=null?', '+d.ma+' mA':'')+(d.w!=null?' ('+c(d.w.toFixed(1))+' W)':'')+(d.t!=null?', '+c(d.t.toFixed(1))+' °C':'');
 var h=d.hist,lo=Math.min.apply(null,h),hi=Math.max.apply(null,h);if(!isFinite(lo)){lo=0;hi=10}if(hi-lo<50){hi=lo+50}line('devc',h,lo,hi,'#64b5f6');
 var g=function(m){return m>=1024?c((m/1024).toFixed(1))+' GB':m+' MB'};
 document.getElementById('dt2').innerHTML='<tr><td>Arbeitsspeicher</td><td>'+g(d.ramFree)+' frei von '+g(d.ramTotal)+'</td></tr><tr><td>Speicher intern</td><td>'+g(d.intFree)+' frei von '+g(d.intTotal)+'</td></tr><tr><td>Prozessor</td><td>'+(d.cpu.length?d.cpu.map(function(x){return x+' MHz'}).join(', '):'Takt nicht freigegeben')+'</td></tr>'}
function tun(d,now){document.getElementById('ctu').className='card'+(fresh(d,now)?'':' old');if(!d){document.getElementById('tl').textContent='Keine Daten: auf dem Handy Sensor > Stimme öffnen';return}
 if(!d.note){document.getElementById('tv').textContent='–';document.getElementById('tl').textContent='Kein klarer Ton'}
 else{document.getElementById('tv').textContent=d.note+'  ('+(d.cents>0?'+':'')+d.cents+' Cent)';document.getElementById('tl').textContent=d.hz.toFixed(1).replace('.',',')+' Hz, Soll '+d.target.toFixed(1).replace('.',',')+' Hz, Kammerton A4 = '+d.a4+' Hz, '+(Math.abs(d.cents)<=5?'gestimmt':d.cents<0?'zu tief':'zu hoch')}
 line('tunc',d.hist,-50,50,'#ffb74d')}
function mot(d,now){document.getElementById('cmo').className='card'+(fresh(d,now)?'':' old');if(!d){document.getElementById('mol').textContent='Keine Daten: auf dem Handy Sensor > Bewegung öffnen';return}
 document.getElementById('mo').textContent=d.n+' Bewegungen';
 document.getElementById('mol').textContent=(d.mv?'JETZT Bewegung im Bild, ':'Bild ruhig, ')+'verändert '+d.chg.toFixed(1).replace('.',',')+' %, Empfindlichkeit '+d.sens+', seit '+new Date(d.since).toLocaleTimeString('de-DE');
 line('moc',d.hours,0,Math.max(3,Math.max.apply(null,d.hours)),'#81c784');
 document.getElementById('mot').innerHTML=d.recent.length?'<tr><td><b>Zeit</b></td></tr>'+d.recent.slice().reverse().map(function(t){return '<tr><td>'+new Date(t).toLocaleTimeString('de-DE')+'</td></tr>'}).join(''):''}
var CAMAT=0,CAMIMG=new Image();
CAMIMG.onload=function(){var c=document.getElementById('camc'),g=c.getContext('2d'),r=CAMIMG.CR||0,sw=r%180==90,w=sw?CAMIMG.naturalHeight:CAMIMG.naturalWidth,h=sw?CAMIMG.naturalWidth:CAMIMG.naturalHeight;
 c.width=w;c.height=h;g.save();g.translate(w/2,h/2);if(CAMIMG.CF)g.scale(-1,1);g.rotate(r*Math.PI/180);g.drawImage(CAMIMG,-CAMIMG.naturalWidth/2,-CAMIMG.naturalHeight/2);g.restore()};
function camv(d,now,share){var k=document.getElementById('ck'),c=document.getElementById('camc'),l=document.getElementById('kl');
 if(!share){k.className='card old';c.style.display='none';l.textContent='Gesperrt. In der App: Menü > Web-Ansicht > „Kamerabild“ freigeben.';return}
 if(!d){k.className='card old';c.style.display='none';l.textContent='Freigegeben, aber noch kein Bild: auf dem Handy Sensor > IR öffnen.';return}
 var ok=fresh(d,now);k.className='card'+(ok?'':' old');c.style.display='block';
 l.textContent='Kamera '+(d.front?'vorn':'hinten')+', Spitze '+d.max+'/255, Mittel '+d.mean+(d.spot?', heller Punkt erkannt':'')+(ok?'':' (Bild veraltet)');
 if(d.at!=CAMAT){CAMAT=d.at;CAMIMG.CR=d.rot;CAMIMG.CF=d.front;CAMIMG.src='/cam'+T+'&n='+d.at}}
var LAST=null;
function save(name,text,type,ext){var a=document.createElement('a');a.href=URL.createObjectURL(new Blob([type=='text/csv'?'\ufeff'+text:text],{type:type+';charset=utf-8'}));
 a.download='refunkzero_'+name+'_'+new Date().toISOString().replace(/[:.]/g,'-').slice(0,19)+ext;document.body.appendChild(a);a.click();document.body.removeChild(a);setTimeout(function(){URL.revokeObjectURL(a.href)},2000)}
function cq(x){if(typeof x=='number')return String(x);return '"'+String(x==null?'':x).replace(/(^|[;,\t\r\n])([\s"]*)([=+\-@])/g,function(m,a,b,c){return a+b+"'"+c}).replace(/"/g,'""')+'"'}
function rowsOf(h,list){return [h.join(',')].concat(list.map(function(r){return r.map(cq).join(',')})).join('\r\n')}
function csv(k){var d=LAST&&LAST[k];if(!d){alert('Noch keine Daten für diese Karte. Auf dem Handy den passenden Tab öffnen.');return}var t;
 if(k=='wifi')t=rowsOf(['ssid','frequenz_mhz','kanal','pegel_dbm'],d.nets.map(function(x){return [x.s,x.f,x.c,x.l]}));
 if(k=='gps')t=rowsOf(['prn','snr_dbhz','elevation_grad','azimut_grad','im_fix'],d.sats.map(function(x){return [x.p,x.n,x.e,x.a,x.u?1:0]}));
 if(k=='mag')t=rowsOf(['nr','feldstaerke_ut'],d.hist.map(function(v,i){return [i,v]}));
 if(k=='sound')t=rowsOf(['nr','pegel_dba_geschaetzt'],d.hist.map(function(v,i){return [i,v]}));
 if(k=='ble')t=rowsOf(['name','signal_dbm','tracker','zuletzt_vor_s'],d.devs.map(function(x){return [x.n,x.r,x.t,x.age]}));
 if(k=='nfc')t=rowsOf(['zeit','typ','uid_gekuerzt','technik','ndef'],d.tags.map(function(x){return [new Date(x.t).toLocaleString('de-DE'),x.ty,x.u,x.te,x.nd]}));
 if(k=='cell')t=rowsOf(['technik','verbunden','pegel_dbm','level'],d.cells.map(function(x){return [x.t,x.reg?1:0,x.dbm,x.lv]}));
 if(k=='alt')t=rowsOf(['nr','hoehe_rel_m'],d.hist.map(function(v,i){return [i,v]}));
 if(k=='device')t=rowsOf(['nr','strom_ma'],d.hist.map(function(v,i){return [i,v]}));
 if(k=='tuner')t=rowsOf(['nr','abweichung_cent'],d.hist.map(function(v,i){return [i,v]}));
 if(k=='motion')t=rowsOf(['zeit','bewegung_nr'],d.recent.map(function(x,i){return [new Date(x).toLocaleString('de-DE'),d.n-d.recent.length+i+1]}));
 if(k=='dns'){d=LAST.dns;if(!d||!d.rows.length){alert('Noch keine DNS-Daten.');return}t=rowsOf(['name','anfragen','gesperrt','zuletzt_vor_s'],d.rows.map(function(x){return [x.d,x.c,x.b,x.age]}))}
 if(k=='net')t=rowsOf(['app','ziel_ip','ziel_port','protokoll','zustand'],d.rows.map(function(x){return [x.a,x.ip,x.p,x.pr,x.st]}));
 save(k,t,'text/csv','.csv')}
var FOLD={};try{FOLD=JSON.parse(localStorage.getItem('rfz_fold')||'{}')}catch(e){}
function foldSave(){try{localStorage.setItem('rfz_fold',JSON.stringify(FOLD))}catch(e){}}
function foldSet(c,v){if(v)c.setAttribute('data-c','1');else c.removeAttribute('data-c');if(c.id){FOLD[c.id]=v?1:0}}
function foldAll(v){document.querySelectorAll('section.card').forEach(function(c){foldSet(c,v)});foldSave()}
document.querySelectorAll('section.card').forEach(function(c){if(c.id&&FOLD[c.id])c.setAttribute('data-c','1');var h=c.querySelector('h2');if(h)h.addEventListener('click',function(e){if(e.target.closest('button'))return;foldSet(c,c.getAttribute('data-c')!='1');foldSave()})});
function saveAll(){if(!LAST){alert('Noch keine Daten');return}save('alles',JSON.stringify(LAST,null,1),'application/json','.json')}
var RD=[],RFRESH=false;
function rr(v){return Math.min(1,Math.max(0.05,(-35-v)/65))}
function drawRadar(){var c=document.getElementById('radar');if(!c)return;var g=c.getContext('2d'),w=c.width,cx=w/2,r=w/2-22;g.clearRect(0,0,w,w);
 g.strokeStyle='#244039';g.fillStyle='#8fb5ae';g.font='17px sans-serif';g.textAlign='center';
 [['sehr nah',-55],['nah',-70],['mittel',-85],['fern',-100]].forEach(function(x){var q=r*rr(x[1]);g.beginPath();g.arc(cx,cx,q,0,7);g.stroke();g.fillText(x[0],cx,cx-q+16)});
 g.beginPath();g.moveTo(cx-r,cx);g.lineTo(cx+r,cx);g.moveTo(cx,cx-r);g.lineTo(cx,cx+r);g.stroke();
 var a=(Date.now()/12%360)*Math.PI/180;g.fillStyle='rgba(0,150,130,0.18)';g.beginPath();g.moveTo(cx,cx);g.arc(cx,cx,r,a-Math.PI/2-0.7,a-Math.PI/2);g.closePath();g.fill();
 g.fillStyle='#fff';g.beginPath();g.arc(cx,cx,5,0,7);g.fill();g.textAlign='left';
 RD.forEach(function(d){var q=r*rr(d.r),an=d.a*Math.PI/180,x=cx+q*Math.sin(an),y=cx-q*Math.cos(an);
  g.fillStyle=d.t?'#e53935':d.s?'#667a75':'#42a5f5';g.beginPath();g.arc(x,y,d.t?10:7,0,7);g.fill();
  if(d.l){g.fillStyle='#e6f2ef';g.font='16px sans-serif';g.fillText(d.l,x+12,y+5)}});
 document.getElementById('radar').style.opacity=RFRESH?1:0.4}
setInterval(drawRadar,60);
function ble(d,now){RFRESH=fresh(d,now);RD=d&&d.dots?d.dots:[];document.getElementById('cb').className='card'+(fresh(d,now)?'':' old');var t=document.getElementById('bl');
 if(!d){document.getElementById('bt').textContent='Keine Daten: auf dem Handy den Tab BLE öffnen';t.innerHTML='';return}
 document.getElementById('rh').textContent='Mitte = das Handy. Die Richtung ist nicht messbar, nur die ungefähre Entfernung (Ringe). Rot = Tracker, grau = lange nicht gesehen.';document.getElementById('bt').textContent=d.devs.length+' Geräte, '+d.devs.filter(function(x){return x.t}).length+' Tracker';
 t.innerHTML='<tr><td><b>Name</b></td><td><b>dBm</b></td><td><b>Tracker</b></td><td><b>zuletzt</b></td></tr>'+d.devs.slice(0,25).map(function(x){return '<tr><td>'+esc(x.n||'(ohne Namen)')+'</td><td>'+x.r+'</td><td>'+esc(x.t||'')+'</td><td>vor '+x.age+' s</td></tr>'}).join('')}
function cell(d,now){document.getElementById('cc').className='card'+(fresh(d,now)?'':' old');var t=document.getElementById('ct');
 if(!d){document.getElementById('cl').textContent='Keine Daten: auf dem Handy den Tab Mobil öffnen';t.innerHTML='';return}
 document.getElementById('cv').textContent=d.dbm!=null?d.dbm+' dBm':'kein Pegel';document.getElementById('cl').textContent=(d.op||'-')+', '+d.nt+(d.level>=0?', Level '+d.level+'/4':'');
 line('cellc',d.hist.map(function(v){return v==null?-120:v}),-120,-50,'#ba68c8');
 t.innerHTML='<tr><td><b>Technik</b></td><td><b>Status</b></td><td><b>dBm</b></td></tr>'+d.cells.map(function(x){return '<tr><td>'+esc(x.t)+'</td><td>'+(x.reg?'verbunden':'Nachbarzelle')+'</td><td>'+(x.dbm!=null?x.dbm:'-')+'</td></tr>'}).join('')}
function nfc(d,now){var t=document.getElementById('ft'),l=document.getElementById('fl');if(!d||!d.tags.length){l.textContent='Noch kein Tag gelesen. Auf dem Handy den Tab NFC öffnen und einen Tag ans Gerät halten.';t.innerHTML='';return}
 l.textContent=d.tags.length+' Tag(s) in dieser Sitzung';
 t.innerHTML='<tr><td><b>Zeit</b></td><td><b>Typ</b></td><td><b>UID</b></td><td><b>NDEF</b></td></tr>'+d.tags.map(function(x){return '<tr><td>'+new Date(x.t).toLocaleTimeString('de-DE')+'</td><td>'+esc(x.ty)+'<br><small>'+esc(x.te)+'</small></td><td>'+esc(x.u)+'</td><td>'+esc(x.nd)+'</td></tr>'}).join('')}
function net(d,now,share,dd){var s=document.getElementById('cn'),t=document.getElementById('nt'),l=document.getElementById('nl'),k=document.getElementById('cd'),u=document.getElementById('dt'),m=document.getElementById('dl2');
 if(!share){s.className='card old';k.className='card old';t.innerHTML='';u.innerHTML='';
  l.textContent='Gesperrt. In der App: Menü > Web-Ansicht > „Netz-Verbindungen“ freigeben.';m.textContent='Gesperrt (gleiche Freigabe wie die Netz-Verbindungen).';return}
 s.className='card'+(fresh(d,now)?'':' old');
 if(!d){l.textContent='Freigegeben, aber noch keine Daten: auf dem Handy den Tab Netz öffnen.';t.innerHTML=''}
 else{l.textContent=d.rows.length+' Verbindungen';t.innerHTML='<tr><td><b>App</b></td><td><b>Ziel</b></td><td><b>Zustand</b></td></tr>'+d.rows.map(function(r){return '<tr><td>'+esc(r.a)+'</td><td>'+esc(r.ip)+':'+r.p+'</td><td>'+esc(r.pr+' '+r.st)+'</td></tr>'}).join('')}
 k.className='card'+(dd&&dd.run?'':' old');
 if(!dd||!dd.run){m.textContent='DNS-Log ist aus. Auf dem Handy: Netz > DNS > „DNS-Log starten“.'}
 else{m.textContent=dd.rows.length+' Namen, '+dd.rows.reduce(function(a,r){return a+r.b},0)+' Anfragen gesperrt. Keine App-Zuordnung.'}
 u.innerHTML=dd&&dd.rows.length?'<tr><td><b>Name</b></td><td><b>Anfragen</b></td><td><b>gesperrt</b></td><td><b>zuletzt</b></td></tr>'+dd.rows.map(function(r){return '<tr><td>'+esc(r.d)+'</td><td>'+r.c+'</td><td>'+(r.b?r.b:'')+'</td><td>vor '+r.age+' s</td></tr>'}).join(''):''}
function esc(x){return String(x).replace(/[&<>"]/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
function tick(){fetch('/api'+T,{cache:'no-store'}).then(function(r){if(!r.ok)throw 0;return r.json()}).then(function(d){
 LAST=d;document.getElementById('st').textContent='live, '+new Date().toLocaleTimeString();
 wifi(d.wifi,d.now);sky(d.gps,d.now);mag(d.mag,d.now);alt(d.alt,d.now);snd(d.sound,d.now);fq(d.sound&&fresh(d.sound,d.now)?d.sound:null);ble(d.ble,d.now);cell(d.cell,d.now);nfc(d.nfc,d.now);dev(d.device,d.now);tun(d.tuner,d.now);mot(d.motion,d.now);camv(d.cam,d.now,d.camShare);net(d.net,d.now,d.netShare,d.dns)}).catch(function(){document.getElementById('st').textContent='keine Verbindung zum Handy'})}
tick();setInterval(tick,1000);
</script></body></html>"""
}
