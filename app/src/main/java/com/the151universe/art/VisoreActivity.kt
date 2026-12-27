package com.the151universe.art

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors

/**
 * Il visore della tasca (#ph18): la copia che il PC ha preparato, scaricata una volta e tenuta in cache.
 *  - «3d» (.glb da Blender): model-viewer di Google, in locale (assets/tasca), dito = gira, pizzica = zoom, l'animazione va da sola;
 *  - «immagine» (.gif di Aseprite, .png): a tutto schermo, i pixel netti, la gif in loop;
 *    la scala più grande che entra lasciando 8 dp di sfondo su ogni lato: ogni bordo dell'immagine si vede (#vw18, S24 18/12:
 *    «the left side is cut off»: il fumetto toccava i bordi dello schermo e il suo margine sottile spariva);
 *    per la pixel art un multiplo intero se perde ≤15% (pixel tutti uguali); pizzica = zoom;
 *  - «pdf» (InDesign): le pagine una sotto l'altra (PdfRenderer), 8 dp di sfondo ai lati come le immagini.
 *  - «gioco» (.zip da Godot, #gd4p): il gioco esportato per il web dal PC, aperto qui dentro e giocato col tocco; lo schermo
 *    si gira da solo per un gioco largo (`tasca.json` nello zip dice la sua misura).
 * Tutto schermo (#tv18): barre del sistema nascoste, uno scorrimento dall'alto o dal basso le riporta per 3 s; il gesto
 * indietro vale al primo colpo (#n8h6). Una copia che non si apre è una frase, mai uno schermo vuoto né un crash.
 * La WebView non va in rete: risponde solo coi file nostri (per un gioco, quelli del suo zip), tutto il resto è rifiutato.
 */
class VisoreActivity : AppCompatActivity() {
    private val lavoro = Executors.newSingleThreadExecutor()
    private var pdf: PdfRenderer? = null
    private var fd: ParcelFileDescriptor? = null
    private lateinit var radice: FrameLayout
    private lateinit var scritta: TextView
    private val fondo by lazy { ContextCompat.getColor(this, R.color.fondo) }
    private val fondoCss by lazy { "#%06X".format(fondo and 0xFFFFFF) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val copia = intent.getStringExtra("copia") ?: return finish()
        val tipo = intent.getStringExtra("tipo") ?: return finish()
        title = intent.getStringExtra("nome")
        radice = FrameLayout(this).apply { setBackgroundColor(fondo) }
        scritta = TextView(this).apply { text = "Getting it from the Box…"; setTextColor(ContextCompat.getColor(this@VisoreActivity, R.color.testo_piano)); textSize = 16f; gravity = Gravity.CENTER
            val m = (24 * resources.displayMetrics.density).toInt(); setPadding(m, 0, m, 0) }
        radice.addView(scritta, FrameLayout.LayoutParams(-1, -1))
        setContentView(radice)
        tuttoSchermo()
        val f = File(File(cacheDir, "tasca").apply { mkdirs() }, "c-$copia")
        // un gioco già aperto una volta vive nella sua cartella: lo zip non serve più e non si riscarica
        val giaAperto = tipo == "gioco" && File(cartellaGioco(f), "index.html").isFile
        lavoro.execute {
            if (!f.isFile && !giaAperto) BoxEditor.tasca(this) { b -> b.get("copie/$copia") }?.let { byte ->
                val t = File(f.parentFile, ".${f.name}.part"); t.writeBytes(byte); if (t.length() == byte.size.toLong()) t.renameTo(f)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!f.isFile && !giaAperto) { scritta.text = "The Box didn't answer. Try again when you're online."; return@runOnUiThread }
                if (tipo == "gioco") return@runOnUiThread gioca(f)
                radice.removeAllViews()
                try { radice.addView(if (tipo == "pdf") pagine(f) else web(f, tipo), FrameLayout.LayoutParams(-1, -1)) }
                catch (_: Exception) { rotta(f) }   // PDF rotto o chiuso, WebView assente
            }
        }
    }

    /** La copia non si apre: lo si dice, e si butta via, così la prossima volta si riscarica intera. */
    private fun rotta(f: File, butta: Boolean = true) {
        if (isFinishing || isDestroyed) return
        if (butta) f.delete()
        radice.removeAllViews()
        scritta.text = "This copy didn't open. Go back and try again; if it still doesn't, open it on the PC."
        radice.addView(scritta, FrameLayout.LayoutParams(-1, -1))
    }

    /**
     * Le barre via. BEHAVIOR_DEFAULT, non «transient»: con quello il primo gesto indietro riportava solo le barre e ce ne
     * voleva un secondo (A52s 24/12, 3/3); così il gesto passa subito. Le barre riportate dal bordo se ne vanno dopo 3 s.
     */
    private fun tuttoSchermo() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        val barre = WindowInsetsControllerCompat(window, window.decorView)
        barre.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        val via = Runnable { barre.hide(WindowInsetsCompat.Type.systemBars()) }
        via.run()
        ViewCompat.setOnApplyWindowInsetsListener(radice) { v, ins ->
            v.removeCallbacks(via)
            if (ins.isVisible(WindowInsetsCompat.Type.statusBars()) || ins.isVisible(WindowInsetsCompat.Type.navigationBars())) v.postDelayed(via, 3000)
            ins
        }
    }

    private fun cartellaGioco(zip: File) = File(zip.parentFile, "g-" + zip.name.removePrefix("c-").removeSuffix(".zip"))

    /** Il gioco: lo zip si apre una volta in una cartella accanto (su un altro filo: sono decine di MB), poi parte. Aperto, lo
     *  zip se ne va, e con lui le versioni vecchie dello stesso gioco (`<id>-<stampo>`): in cache resta una copia sola. */
    private fun gioca(zip: File) {
        scritta.text = "Getting the game ready…"
        val dir = cartellaGioco(zip)
        lavoro.execute {
            val pronto = File(dir, "index.html").isFile || TascaDati.apriZip(zip, dir).also { ok ->
                if (ok) { zip.delete(); val id = dir.name.substringBeforeLast('-')
                    dir.parentFile?.listFiles()?.forEach { if (it.isDirectory && it != dir && it.name.substringBeforeLast('-') == id) it.deleteRecursively() } }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!pronto) return@runOnUiThread rotta(zip)
                val (largo, alto) = TascaDati.misuraGioco(runCatching { File(dir, "tasca.json").readText() }.getOrNull())
                if (largo > alto) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                radice.removeAllViews()
                try { radice.addView(giocoWeb(zip, dir), FrameLayout.LayoutParams(-1, -1)) } catch (_: Exception) { rotta(zip) }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun giocoWeb(zip: File, dir: File): WebView = WebView(this).apply {
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true; settings.domStorageEnabled = true   // i salvataggi del gioco restano sul telefono
        settings.mediaPlaybackRequiresUserGesture = false                       // la musica parte col gioco
        settings.allowFileAccess = false; settings.allowContentAccess = false
        isFocusable = true; isFocusableInTouchMode = true
        keepScreenOn = true   // un gioco fermo sul titolo o giocato col controller: lo schermo non si spegne (A52s: nero dopo 60 s)
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse {
                val u = req.url
                val nome = u.path?.removePrefix("/gioco/")
                // solo i file dello zip, per nome semplice: niente cartelle, niente «..», niente rete
                if (u.host == "tasca.local" && u.path?.startsWith("/gioco/") == true && nome != null && TascaDati.nomeDiGioco(nome)) {
                    val file = File(dir, nome)
                    if (file.isFile) return WebResourceResponse(TascaDati.tipoDiGioco(nome), null, 200, "OK",
                        mapOf("Content-Length" to file.length().toString(), "Cache-Control" to "no-store"), FileInputStream(file))
                }
                return WebResourceResponse("text/plain", "utf-8", 403, "No", emptyMap(), "".byteInputStream())
            }
            override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { rotta(zip, butta = false); view.destroy(); return true }
        }
        gioco = this
        loadUrl("https://tasca.local/gioco/index.html")
    }

    private var gioco: WebView? = null
    /** Il gioco si ferma quando l'app va dietro (musica compresa) e riparte tornando. */
    override fun onPause() { super.onPause(); gioco?.onPause() }
    override fun onResume() { super.onResume(); gioco?.onResume() }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(f: File, tipo: String): WebView = WebView(this).apply {
        setBackgroundColor(fondo)
        settings.javaScriptEnabled = true   // 3d: model-viewer; immagine: la scala (nessuna rete comunque: filtro sotto)
        if (tipo != "3d") { settings.setSupportZoom(true); settings.builtInZoomControls = true; settings.displayZoomControls = false }
        settings.allowFileAccess = false; settings.allowContentAccess = false
        val pagina = if (tipo == "3d") """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1">
            <script type=module src="https://tasca.local/mv.js"></script>
            <style>html,body{margin:0;height:100%;background:$fondoCss}model-viewer{width:100%;height:100%;--poster-color:transparent}</style></head>
            <body><model-viewer src="https://tasca.local/copia" camera-controls touch-action="none" autoplay shadow-intensity="1" exposure="1"
            min-camera-orbit="auto 0deg 0m" max-camera-orbit="auto 180deg auto" min-field-of-view="10deg"
            interaction-prompt="none"></model-viewer><script>
            document.querySelector('model-viewer').addEventListener('error',function(e){if(e.detail&&e.detail.type=='loadfailure')new Image().src='https://tasca.local/rotta'});
            </script></body></html>"""
        else """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1,maximum-scale=8">
            <style>html,body{margin:0;height:100%;background:$fondoCss;overflow:hidden}img{position:absolute;image-rendering:pixelated;visibility:hidden}</style></head>
            <body><img id=i src="https://tasca.local/copia"><script>
            var i=document.getElementById('i');
            function scala(){var w=i.naturalWidth,h=i.naturalHeight;if(!w)return;var d=window.devicePixelRatio||1,
              W=document.documentElement.clientWidth,H=document.documentElement.clientHeight,M=8,s=Math.min((W-2*M)*d/w,(H-2*M)*d/h),k=Math.floor(s);
              if(k>=1&&k/s>=0.85)s=k;var cw=w*s/d,ch=h*s/d;
              i.style.width=cw+'px';i.style.height=ch+'px';i.style.left=(W-cw)/2+'px';i.style.top=(H-ch)/2+'px';i.style.visibility='visible'}
            i.onerror=function(){new Image().src='https://tasca.local/rotta'};
            i.onload=scala;window.addEventListener('resize',scala);if(i.complete)scala();
            </script></body></html>"""
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse {
                val u = req.url
                if (u.host == "tasca.local") when (u.path) {
                    "/pagina" -> return WebResourceResponse("text/html", "utf-8", pagina.byteInputStream())
                    "/mv.js" -> return WebResourceResponse("text/javascript", "utf-8", assets.open("tasca/model-viewer.min.js"))
                    "/rotta" -> runOnUiThread { rotta(f) }   // la pagina dice che la copia non si legge
                    "/copia" -> return WebResourceResponse(when (f.extension.lowercase()) {
                        "glb" -> "model/gltf-binary"; "gif" -> "image/gif"; else -> "image/png" }, null, FileInputStream(f))
                }
                return WebResourceResponse("text/plain", "utf-8", 403, "No", emptyMap(), "".byteInputStream())   // niente rete
            }
            /** Il motore del 3D è morto (memoria): senza questo si chiude tutta l'app. */
            override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { rotta(f, butta = false); view.destroy(); return true }
        }
        loadUrl("https://tasca.local/pagina")   // anche la pagina passa dal filtro: tutto il resto è rifiutato
    }

    private fun pagine(f: File): RecyclerView {
        val d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); fd = d
        val r = PdfRenderer(d); pdf = r
        val bordo = (8 * resources.displayMetrics.density).toInt()
        val larg = resources.displayMetrics.widthPixels - 2 * bordo
        val fatte = LruCache<Int, Bitmap>(6)
        return RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@VisoreActivity)
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = r.pageCount
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(ImageView(parent.context).apply {
                    adjustViewBounds = true; setPadding(bordo, 0, bordo, 12)
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                }) {}
                override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
                    val b = fatte.get(i) ?: try { synchronized(r) {
                        r.openPage(i).use { p ->
                            Bitmap.createBitmap(larg, (larg.toFloat() * p.height / p.width).toInt(), Bitmap.Config.ARGB_8888).also { bm ->
                                bm.eraseColor(Color.WHITE); p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }.also { fatte.put(i, it) } } catch (_: Exception) { h.itemView.post { rotta(f) }; null }
                    (h.itemView as ImageView).setImageBitmap(b)
                }
            }
        }
    }

    override fun onDestroy() { super.onDestroy(); pdf?.close(); fd?.close(); gioco?.destroy() }
}
