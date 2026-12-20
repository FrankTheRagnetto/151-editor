package com.the151universe.art

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * 151 Editor sul telefono = la tasca dei progetti: sul telefono non si modifica niente.
 * Casa: le sei porte come sul PC. Porta: la libreria (anteprima, nome, cartella, ✓); tocco = il visore; tieni premuto =
 * la selezione di 151 Storage: completato, cestino, rinomina (richieste al PC) nella barra in basso.
 * «+ New project»: i video del telefono diventano un «To do» di FilmCraft.
 */
class TascaActivity : AppCompatActivity() {
    private companion object { const val ALTA = 110 }   // altezza dell'anteprima nella scheda, dp
    /** L'indice e le richieste: un filo loro, mai dietro alle anteprime. */
    private val lavoro = Executors.newSingleThreadExecutor()
    /** Le anteprime: l'ultima chiesta per prima (quelle sullo schermo), e una scheda già scorsa via non si scarica. */
    private val lavoroMini = java.util.concurrent.ThreadPoolExecutor(1, 1, 0, java.util.concurrent.TimeUnit.MILLISECONDS,
        object : java.util.concurrent.LinkedBlockingDeque<Runnable>() { override fun offer(e: Runnable) = offerFirst(e) })
    private val volute = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Richieste già vere sullo schermo, finché l'indice del PC non le mostra fatte (TascaDati.Attesa). */
    private val attese = ArrayList<TascaDati.Attesa>()
    private val vista get() = indice?.let { TascaDati.conAttese(it, attese) }
    /** Le immagini in memoria, contate in byte (le anteprime pixel art si allargano a multipli interi). */
    private val miniature = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var indice: TascaDati.Indice? = null
    private var porta: TascaDati.Porta? = null
    private var filtro = TascaDati.Filtro.DAFARE
    /** La ricerca della stanza (come sul PC): resta finché si è nella stessa stanza, si svuota uscendo. */
    private var cerca = ""
    private lateinit var radice: FrameLayout
    private lateinit var stato: TextView
    private val cache by lazy { File(cacheDir, "tasca").apply { mkdirs() } }
    private val salvato by lazy { File(filesDir, "tasca-indice.json") }

    private var nomeNuovo = ""
    private val scegliVideo = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) carica(nomeNuovo, uris)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private fun colore(id: Int) = ContextCompat.getColor(this, id)
    private fun fondo(c: Int, r: Int = 16) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BoxEditor.avvia(this)
        radice = FrameLayout(this).apply { setBackgroundColor(colore(R.color.fondo)) }
        setContentView(radice)
        barre()
        stato = testo("", 13, R.color.testo_piano)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (scelte.isNotEmpty()) esci() else if (porta != null) { porta = null; mostra() } else finish() }
        })
        indice = runCatching { TascaDati.leggi(salvato.readText()) }.getOrNull()
        mostra()
        aggiorna()
    }

    /**
     * Le barre del telefono (ora, icone, gesti) non coprono mai la tasca.
     * Da Android 15 l'app disegna sotto le barre per forza: qui lo fa su ogni telefono (stessa pagina ovunque)
     * e la radice si scosta di quanto sono alte barre e foro della fotocamera.
     */
    private fun barre() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(radice) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun onRestart() { super.onRestart(); aggiorna() }

    /** In background la connessione si chiude: al ritorno una nuova, mai una morta nel sonno. */
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) lavoro.execute { BoxEditor.chiudiTasca() } }

    override fun onDestroy() { super.onDestroy(); lavoroMini.shutdownNow(); lavoro.shutdown() }

    /** L'indice dalla Box (il PC lo rifà ogni pochi minuti); senza rete resta quello di prima. */
    private fun aggiorna() {
        stato.text = "Checking the Box…"
        lavoro.execute {
            val testo = BoxEditor.tasca(this) { b -> b.get("indice.json") }?.toString(Charsets.UTF_8)
            val nuovo = testo?.let { runCatching { TascaDati.leggi(it) }.getOrNull() }
            if (nuovo != null) runCatching { val t = File(filesDir, "tasca-indice.json.${android.os.Process.myPid()}.tmp"); t.writeText(testo); t.renameTo(salvato) }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                // lo stesso indice di prima (il PC non l'ha rifatto): niente pagina ridisegnata sotto il dito (sfarfallava,
                // e una rinomina appena fatta tornava indietro per un attimo)
                val cambiato = nuovo != null && nuovo.aggiornato != indice?.aggiornato
                if (nuovo != null) attese.removeAll { TascaDati.fatta(it, nuovo) }
                if (cambiato) { indice = nuovo; mostra() } else if (indice == null) mostra()
                stato.text = when {
                    nuovo != null -> "Updated by the PC at " + SimpleDateFormat("HH:mm").format(Date(nuovo.aggiornato))
                    BoxEditor.consegna == null -> "This phone is not connected to the Box."
                    indice != null -> "Offline: showing what the PC sent last time."
                    else -> "The Box didn't answer" + (BoxEditor.ultimoErrore?.let { ": $it" } ?: ".")
                }
            }
        }
    }

    private fun testo(s: String, sp: Int, c: Int, grassetto: Boolean = false) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp.toFloat()); setTextColor(colore(c))
        if (grassetto) typeface = Typeface.DEFAULT_BOLD
    }

    private fun icona(p: TascaDati.Porta): Bitmap? = miniature.get("icona-" + p.icona)
        ?: runCatching { assets.open("tasca/${p.icona}.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()?.also { miniature.put("icona-" + p.icona, it) }

    /** Dove era la lista: una scheda tolta o rinominata non riporta la pagina in cima (stessa stanza, stesso filtro). */
    private var lista: RecyclerView? = null
    private var listaDi: Pair<String, TascaDati.Filtro>? = null
    /** La selezione come in 151 Storage: gli id delle schede scelte; le schede della stanza che si vede. */
    private val scelte = LinkedHashSet<String>()
    private var mostrate: List<TascaDati.Voce> = emptyList()

    private fun mostra() {
        val dove = lista?.layoutManager?.onSaveInstanceState()?.takeIf { porta?.let { it.programma to filtro } == listaDi }
        lista = null; listaDi = null
        val scrive = radice.findViewWithTag<View>("cerca")?.hasFocus() == true   // l'indice nuovo arriva mentre si scrive: il campo resta suo
        radice.removeAllViews()
        (stato.parent as? ViewGroup)?.removeView(stato)
        val p = porta
        if (p == null) { scelte.clear(); cerca = ""; casa() } else libreria(p)
        if (dove != null) lista?.layoutManager?.onRestoreInstanceState(dove)
        if (scrive) radice.findViewWithTag<EditText>("cerca")?.requestFocus()
    }

    /**
     * Casa: titolo, le sei porte in tre file, «+ New project». Le file si dividono l'altezza che resta (peso 1): la pagina
     * sta sempre in uno schermo e non scorre;
     * l'icona prende lo spazio libero della sua scheda, al massimo 96 dp.
     */
    private fun casa() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(12)) }
        col.addView(testo(applicationInfo.loadLabel(packageManager).toString(), 28, R.color.testo, true))
        col.addView(stato)
        val conta = vista?.voci?.groupingBy { it.programma }?.eachCount() ?: emptyMap()
        val griglia = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "porte" }
        for (riga in TascaDati.PORTE.chunked(2)) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (d in riga) r.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = fondo(colore(R.color.carta), 20); setPadding(dp(10), dp(10), dp(10), dp(10))
                addView(ImageView(this@TascaActivity).apply {
                    setImageBitmap(icona(d)); scaleType = ImageView.ScaleType.FIT_CENTER
                    addOnLayoutChangeListener { v, _, t, _, b, _, _, _, _ ->   // più alta di 96 dp: l'icona resta di 96 dp, centrata
                        val pad = ((b - t) - dp(96)).coerceAtLeast(0) / 2
                        if (v.paddingTop != pad) v.post { v.setPadding(0, pad, 0, pad) }
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(testo(d.programma, 20, R.color.testo, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
                addView(testo(d.stanza, 14, R.color.testo_piano).apply { gravity = Gravity.CENTER })
                addView(testo("${conta[d.programma] ?: 0} projects", 14, R.color.accento).apply { gravity = Gravity.CENTER })
                setOnClickListener { porta = d; filtro = TascaDati.Filtro.DAFARE; mostra() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
            griglia.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        col.addView(griglia, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        col.addView(MaterialButton(this).apply {
            text = "+ New project from videos"; textSize = 17f; minHeight = dp(56)
            setOnClickListener { chiediNome() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        radice.addView(col)
    }

    private fun libreria(p: TascaDati.Porta) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(16), dp(12), 0) }
        val testa = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // in selezione la testa dice «N selected» e la ‹ diventa la X che ne esce (segnaScelte)
        testa.addView(testo("‹", 34, R.color.testo).apply { tag = "indietro"; minWidth = dp(40); setPadding(dp(4), 0, dp(12), dp(4))
            setOnClickListener { if (scelte.isNotEmpty()) esci() else { porta = null; mostra() } } })
        testa.addView(ImageView(this).apply { setImageBitmap(icona(p)); tag = "logo" }, LinearLayout.LayoutParams(dp(36), dp(36)))
        testa.addView(testo(p.programma, 24, R.color.testo, true).apply { tag = "titolo"; setPadding(dp(10), 0, 0, 0) })
        col.addView(testa)
        col.addView(stato)
        val chip = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        for (f in TascaDati.Filtro.entries) chip.addView(Chip(this).apply {
            text = f.nome; isCheckable = true; isChecked = f == filtro
            setOnClickListener { filtro = f; scelte.clear(); mostra() }
        })
        col.addView(chip)
        // la ricerca: filtra a ogni lettera senza rifare la pagina (tastiera e cursore restano); «fatto» chiude la tastiera
        col.addView(EditText(this).apply {
            tag = "cerca"; hint = "Search"; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_DONE
            setText(cerca); setSelection(text.length)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(colore(R.color.testo)); setHintTextColor(colore(R.color.testo_piano))
            background = fondo(colore(R.color.carta), 12); setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnEditorActionListener { v, azione, _ ->
                if (azione != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0); v.clearFocus(); true
            }
            doAfterTextChanged { s -> val q = s?.toString().orEmpty(); if (q != cerca) { cerca = q; filtra(p) } }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4), dp(2), dp(4), dp(6)) })
        col.addView(testo("", 16, R.color.testo_piano).apply { tag = "vuoto"; visibility = View.GONE; setPadding(dp(8), dp(24), dp(8), 0) })
        col.addView(RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@TascaActivity, 2)
            lista = this; listaDi = p.programma to filtro
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // la barra della selezione: sotto la griglia, dentro la radice già scostata dalle barre del telefono
        col.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "scelte"; visibility = View.GONE; background = fondo(colore(R.color.carta)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { setMargins(0, dp(6), 0, dp(8)) })
        radice.addView(col)
        filtra(p)
    }

    /** Le schede della stanza con filtro e ricerca, nella griglia già fatta: a ogni lettera, senza rifare la pagina. */
    private fun filtra(p: TascaDati.Porta) {
        val voci = vista?.let { TascaDati.libreria(it, p.programma, filtro, cerca) } ?: emptyList()
        mostrate = voci
        scelte.retainAll(voci.filterNot { TascaDati.soloGuarda(it.programma) }.map { it.id }.toSet())   // cestinate, sparite o nascoste dalla ricerca: fuori
        volute.clear()
        radice.findViewWithTag<TextView>("vuoto")?.apply {
            visibility = if (voci.isEmpty()) View.VISIBLE else View.GONE
            text = when { indice == null -> "Nothing yet: the PC hasn't sent your projects."; cerca.isNotBlank() -> "No project matches “${cerca.trim()}”."; else -> "Nothing here." }
        }
        lista?.adapter = Schede(voci)
        segnaScelte()
    }

    /** Tieni premuto (o tocco a selezione aperta): la scheda entra o esce. Godot non si sceglie (solo da guardare). */
    private fun scegli(x: TascaDati.Voce) {
        if (TascaDati.soloGuarda(x.programma)) return
        if (!scelte.remove(x.id)) scelte += x.id
        lista?.adapter?.let { it.notifyItemRangeChanged(0, it.itemCount, "segni") }   // le caselle compaiono o spariscono su tutte
        segnaScelte()
    }

    private fun esci() { scelte.clear(); lista?.adapter?.let { it.notifyItemRangeChanged(0, it.itemCount, "segni") }; segnaScelte() }

    /** Testa e barra secondo la selezione, come MainBarra.renderSelBar di 151 Storage: «N selected», la X, le azioni in basso. */
    private fun segnaScelte() {
        val n = scelte.size
        val sel = mostrate.filter { it.id in scelte }
        radice.findViewWithTag<TextView>("indietro")?.apply { text = if (n > 0) "✕" else "‹"; setTextSize(TypedValue.COMPLEX_UNIT_SP, if (n > 0) 26f else 34f) }
        radice.findViewWithTag<View>("logo")?.visibility = if (n > 0) View.GONE else View.VISIBLE
        radice.findViewWithTag<TextView>("titolo")?.text = if (n > 0) "$n selected" else porta?.programma
        val barra = radice.findViewWithTag<LinearLayout>("scelte") ?: return
        barra.removeAllViews(); barra.visibility = if (n > 0) View.VISIBLE else View.GONE
        if (n == 0) return
        fun azione(s: String, fai: () -> Unit) = barra.addView(MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = s; textSize = 15f; isAllCaps = false; maxLines = 1; setTextColor(colore(R.color.testo)); setOnClickListener { fai() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        val fatti = sel.all { it.completato }   // tutti già fatti → «To do»; se no, tutti completati
        // una parola per bottone: tre ci stanno senza tagliarsi
        azione(if (fatti) "To do" else "Complete") {
            val ok = if (fatti) "marked as to do." else "marked completed."
            chiedi(sel.map { TascaDati.Attesa("completato", it.rel, si = !fatti) }, if (n == 1) ok.replaceFirstChar { it.uppercase() } else "$n projects $ok")
        }
        azione("Trash") { cestina(sel) }
        if (n == 1) azione("Rename") { rinomina(sel[0]) }   // rinomina: solo con una scheda sola
    }

    private fun cestina(sel: List<TascaDati.Voce>) {
        AlertDialog.Builder(this).setTitle(if (sel.size == 1) "Move “${sel[0].nome}” to the Trash?" else "Move ${sel.size} projects to the Trash?")
            .setMessage("You can restore ${if (sel.size == 1) "it" else "them"} from the Trash in 151 Storage for 30 days.")
            .setPositiveButton("Move to Trash") { _, _ ->
                chiedi(sel.map { TascaDati.Attesa("cestina", it.rel) }, if (sel.size == 1) "Moved to the Trash." else "${sel.size} projects moved to the Trash.")
            }.setNegativeButton("Cancel", null).show()
    }

    private inner class Schede(val voci: List<TascaDati.Voce>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = voci.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val v = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }
                background = fondo(colore(R.color.carta), 14); clipToOutline = true
            }
            // l'anteprima con la casella della selezione in alto a destra (come le celle di 151 Storage)
            v.addView(FrameLayout(parent.context).apply {
                addView(ImageView(parent.context).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE; setBackgroundColor(colore(R.color.riga)); tag = "img" },
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(testo("", 15, R.color.bianco, true).apply { gravity = Gravity.CENTER; visibility = View.GONE; tag = "segno" },
                    FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(8), dp(8), 0) })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ALTA)))
            v.addView(testo("", 15, R.color.testo, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(10), dp(8), dp(10), 0); tag = "nome" })
            v.addView(testo("", 12, R.color.testo_piano).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.START; setPadding(dp(10), 0, dp(10), dp(8)); tag = "dove" })
            return object : RecyclerView.ViewHolder(v) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val x = voci[i]; val v = h.itemView
            (v.findViewWithTag<TextView>("nome")).text = (if (x.completato) "✓ " else "") + x.nome
            (v.findViewWithTag<TextView>("dove")).text = x.cartella
            val img = v.findViewWithTag<ImageView>("img")
            (img.getTag(R.id.voce) as? String)?.let { volute.remove(it) }
            img.setImageBitmap(null); img.tag = "img"; img.setTag(R.id.voce, x.id); volute.add(x.id)
            miniatura(x) { b -> if (img.getTag(R.id.voce) == x.id) img.setImageBitmap(b) }
            // selezione aperta: il tocco sceglie, non apre (PhotosPane.tap); Godot a selezione aperta non fa niente
            v.setOnClickListener { if (scelte.isEmpty()) apri(x) else scegli(x) }
            if (TascaDati.soloGuarda(x.programma)) v.setOnLongClickListener(null) else v.setOnLongClickListener { scegli(x); true }
            segna(v, x)
        }
        /** Solo la selezione cambiata: caselle e bordo, senza rifare anteprime e testi. */
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) onBindViewHolder(h, i) else segna(h.itemView, voci[i])
        }
    }

    /** La scheda scelta: casella piena col ✓ e bordo d'accento; a selezione aperta le altre hanno la casella vuota. */
    private fun segna(v: View, x: TascaDati.Voce) {
        val on = x.id in scelte
        v.findViewWithTag<TextView>("segno")?.apply {
            visibility = if (scelte.isNotEmpty() && !TascaDati.soloGuarda(x.programma)) View.VISIBLE else View.GONE
            text = if (on) "✓" else ""
            background = (if (on) fondo(colore(R.color.accento), 6) else fondo(colore(R.color.velo_etichetta), 6).apply { setStroke(dp(2), colore(R.color.bianco)) })
        }
        v.foreground = if (on) GradientDrawable().apply { setStroke(dp(3), colore(R.color.accento)); cornerRadius = dp(14).toFloat() } else null
    }

    /** L'interno di una scheda in px: metà della pagina meno margini, alta [ALTA] dp. */
    private fun scheda(): Pair<Int, Int> {
        val largo = (radice.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) - radice.paddingLeft - radice.paddingRight
        return ((largo - dp(24)) / 2 - dp(10)) to dp(ALTA)
    }

    /** La miniatura: memoria → disco → Box (una volta). */
    private fun miniatura(x: TascaDati.Voce, fatto: (Bitmap?) -> Unit) {
        val nome = x.anteprima ?: return fatto(porta?.let { icona(it) })
        miniature.get(nome)?.let { return fatto(it) }
        lavoroMini.execute {
            val f = File(cache, "a-$nome")
            if (!f.isFile && x.id !in volute) return@execute   // scorsa via prima del suo turno: la scaricherà chi la rivede
            if (!f.isFile) BoxEditor.tasca(this) { b -> b.get("anteprime/$nome") }?.let { byte -> val t = File(cache, ".a-$nome.part"); t.writeBytes(byte); t.renameTo(f) }
            val b = (if (f.isFile) BitmapFactory.decodeFile(f.path) else null)?.let { o ->
                val (w, h) = TascaDati.misuraAnteprima(o.width, o.height, scheda().first, scheda().second, x.programma)
                if (w == o.width && h == o.height) o else Bitmap.createScaledBitmap(o, w, h, false)   // false = pixel netti
            }
            b?.let { miniature.put(nome, it) }
            runOnUiThread { if (!isFinishing) fatto(b ?: porta?.let { icona(it) }) }
        }
    }

    private fun apri(x: TascaDati.Voce) {
        val tipo = TascaDati.visore(x)
        if (tipo == null) { Toast.makeText(this, if (x.programma == "FilmCraft") "Video projects open on the PC." else if (TascaDati.soloGuarda(x.programma)) "Games open in Godot on the PC." else "The PC hasn't made a phone copy of this yet.", Toast.LENGTH_LONG).show(); return }
        startActivity(Intent(this, VisoreActivity::class.java).putExtra("copia", x.copia).putExtra("nome", x.nome).putExtra("tipo", tipo))
    }

    private fun rinomina(x: TascaDati.Voce) {
        val campo = EditText(this).apply { setText(x.nome); setSelection(text.length); setSingleLine() }
        AlertDialog.Builder(this).setTitle("Rename").setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(campo) })
            .setPositiveButton("Rename") { _, _ ->
                val n = campo.text.toString()
                if (!TascaDati.nomeBuono(n)) Toast.makeText(this, "That name can't be used.", Toast.LENGTH_SHORT).show()
                else chiedi(listOf(TascaDati.Attesa("rinomina", x.rel, n)), "Renamed.")
            }.setNegativeButton("Cancel", null).show()
    }

    /** Le richieste al PC, una per scheda: vere sullo schermo SUBITO, poi scritte nella tasca in un giro solo sul
     *  filo [lavoro], un Toast per tutte; il PC le fa entro pochi minuti. La selezione si chiude. La Box non risponde →
     *  le schede non scritte tornano com'erano e lo si dice. */
    private fun chiedi(lotto: List<TascaDati.Attesa>, ok: String) {
        attese += lotto; scelte.clear(); mostra()
        lavoro.execute {
            val perse = lotto.filterNot { a ->
                val nome = TascaDati.nomeAzione(System.currentTimeMillis(), java.util.UUID.randomUUID().toString().take(8))
                BoxEditor.tasca(this) { b -> b.putAtomic("azioni/$nome", TascaDati.json(a).toByteArray()); true } == true
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                val tante = lotto.size > 1
                if (perse.isEmpty()) Toast.makeText(this, "$ok The PC applies ${if (tante) "them" else "it"} in a few minutes.", Toast.LENGTH_SHORT).show()
                else {
                    attese -= perse.toSet(); mostra()
                    Toast.makeText(this, if (perse.size == lotto.size) "The Box didn't answer: nothing changed."
                        else "The Box didn't answer: ${perse.size} of ${lotto.size} projects didn't change.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun chiediNome() {
        val campo = EditText(this).apply { hint = "Project name"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("New project").setMessage("Pick the videos to edit on the PC. They'll be waiting in FilmCraft, under To do.")
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(campo) })
            .setPositiveButton("Pick videos") { _, _ ->
                val n = campo.text.toString().trim()
                if (!TascaDati.nomeBuono(n)) { Toast.makeText(this, "Give the project a name first.", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                nomeNuovo = n
                scegliVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun carica(nome: String, uris: List<android.net.Uri>) {
        val barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        val scritta = testo("Starting…", 14, R.color.testo_piano)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(barra); addView(scritta) }
        val d = AlertDialog.Builder(this).setTitle("Uploading ${uris.size} videos").setView(box).setCancelable(false).show()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lavoro.execute {
            var ultimo = 0L
            val e = TascaCarica.carica(this, nome, uris) { fatto, tot ->
                val t = System.currentTimeMillis()
                if (t - ultimo > 200) { ultimo = t; runOnUiThread { barra.progress = (fatto * 1000 / tot).toInt(); scritta.text = "${fatto / 1_048_576} of ${tot / 1_048_576} MB" } }
            }
            runOnUiThread {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (isFinishing) return@runOnUiThread
                d.dismiss()
                AlertDialog.Builder(this).setTitle(if (e.errore == null) "Uploaded" else "Not finished")
                    .setMessage(e.errore?.let { "$it\n\n${e.caricate} of ${uris.size} videos arrived. Try again: the ones already there are replaced." }
                        ?: "«$nome» will be in FilmCraft on the PC, under To do, in a few minutes.")
                    .setPositiveButton("OK", null).show()
            }
        }
    }
}
