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
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors

/**
 * Il visore della tasca: la copia che il PC ha preparato, scaricata una volta e tenuta in cache.
 *  - «3d» (.glb da Blender): model-viewer di Google, in locale (assets/tasca), dito = gira, pizzica = zoom, l'animazione va da sola;
 *  - «immagine» (.gif di Aseprite, .png): a tutto schermo, i pixel netti, la gif in loop;
 *    la scala più grande che entra lasciando 8 dp di sfondo su ogni lato: ogni bordo dell'immagine si vede (
 *    «the left side is cut off»: il fumetto toccava i bordi dello schermo e il suo margine sottile spariva);
 *    per la pixel art un multiplo intero se perde ≤15% (pixel tutti uguali); pizzica = zoom;
 *  - «pdf» (InDesign): le pagine una sotto l'altra (PdfRenderer), 8 dp di sfondo ai lati come le immagini.
 * Tutto schermo: barre del sistema nascoste, uno scorrimento dal bordo le riporta.
 * La WebView non va in rete: risponde solo con i due file nostri, tutto il resto è rifiutato.
 */
class VisoreActivity : AppCompatActivity() {
    private val lavoro = Executors.newSingleThreadExecutor()
    private var pdf: PdfRenderer? = null
    private var fd: ParcelFileDescriptor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val copia = intent.getStringExtra("copia") ?: return finish()
        val tipo = intent.getStringExtra("tipo") ?: return finish()
        title = intent.getStringExtra("nome")
        val radice = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#1E1E1E")) }
        val scritta = TextView(this).apply { text = "Getting it from the Box…"; setTextColor(Color.parseColor("#9A9A9A")); textSize = 16f; gravity = Gravity.CENTER }
        radice.addView(scritta, FrameLayout.LayoutParams(-1, -1))
        setContentView(radice)
        tuttoSchermo()
        val f = File(File(cacheDir, "tasca").apply { mkdirs() }, "c-$copia")
        lavoro.execute {
            if (!f.isFile) BoxEditor.tasca(this) { b -> b.get("copie/$copia") }?.let { byte ->
                val t = File(f.parentFile, ".${f.name}.part"); t.writeBytes(byte); if (t.length() == byte.size.toLong()) t.renameTo(f)
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (!f.isFile) { scritta.text = "The Box didn't answer. Try again when you're online."; return@runOnUiThread }
                radice.removeAllViews()
                radice.addView(if (tipo == "pdf") pagine(f) else web(f, tipo), FrameLayout.LayoutParams(-1, -1))
            }
        }
    }

    private fun tuttoSchermo() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(f: File, tipo: String): WebView = WebView(this).apply {
        setBackgroundColor(Color.parseColor("#1E1E1E"))
        settings.javaScriptEnabled = true   // 3d: model-viewer; immagine: la scala (nessuna rete comunque: filtro sotto)
        if (tipo != "3d") { settings.setSupportZoom(true); settings.builtInZoomControls = true; settings.displayZoomControls = false }
        settings.allowFileAccess = false; settings.allowContentAccess = false
        val pagina = if (tipo == "3d") """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1">
            <script type=module src="https://tasca.local/mv.js"></script>
            <style>html,body{margin:0;height:100%;background:#1E1E1E}model-viewer{width:100%;height:100%;--poster-color:transparent}</style></head>
            <body><model-viewer src="https://tasca.local/copia" camera-controls touch-action="none" autoplay shadow-intensity="1" exposure="1"
            min-camera-orbit="auto 0deg 0m" max-camera-orbit="auto 180deg auto" min-field-of-view="10deg"
            interaction-prompt="none"></model-viewer></body></html>"""
        else """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1,maximum-scale=8">
            <style>html,body{margin:0;height:100%;background:#1E1E1E;overflow:hidden}img{position:absolute;image-rendering:pixelated;visibility:hidden}</style></head>
            <body><img id=i src="https://tasca.local/copia"><script>
            var i=document.getElementById('i');
            function scala(){var w=i.naturalWidth,h=i.naturalHeight;if(!w)return;var d=window.devicePixelRatio||1,
              W=document.documentElement.clientWidth,H=document.documentElement.clientHeight,M=8,s=Math.min((W-2*M)*d/w,(H-2*M)*d/h),k=Math.floor(s);
              if(k>=1&&k/s>=0.85)s=k;var cw=w*s/d,ch=h*s/d;
              i.style.width=cw+'px';i.style.height=ch+'px';i.style.left=(W-cw)/2+'px';i.style.top=(H-ch)/2+'px';i.style.visibility='visible'}
            i.onload=scala;window.addEventListener('resize',scala);if(i.complete)scala();
            </script></body></html>"""
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse {
                val u = req.url
                if (u.host == "tasca.local") when (u.path) {
                    "/pagina" -> return WebResourceResponse("text/html", "utf-8", pagina.byteInputStream())
                    "/mv.js" -> return WebResourceResponse("text/javascript", "utf-8", assets.open("tasca/model-viewer.min.js"))
                    "/copia" -> return WebResourceResponse(when (f.extension.lowercase()) {
                        "glb" -> "model/gltf-binary"; "gif" -> "image/gif"; else -> "image/png" }, null, FileInputStream(f))
                }
                return WebResourceResponse("text/plain", "utf-8", 403, "No", emptyMap(), "".byteInputStream())   // niente rete
            }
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
                    val b = fatte.get(i) ?: synchronized(r) {
                        r.openPage(i).use { p ->
                            Bitmap.createBitmap(larg, (larg.toFloat() * p.height / p.width).toInt(), Bitmap.Config.ARGB_8888).also { bm ->
                                bm.eraseColor(Color.WHITE); p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }.also { fatte.put(i, it) }
                    (h.itemView as ImageView).setImageBitmap(b)
                }
            }
        }
    }

    override fun onDestroy() { super.onDestroy(); pdf?.close(); fd?.close() }
}
