package com.the151universe.art

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * 151 Editor sul telefono = la tasca dei progetti (#ph18, 18/12: «I'm never supposed to edit anything on the phone»).
 * Casa: le sei porte come sul PC. Porta: la libreria (anteprima, nome, cartella, ✓); tocco = il visore; tieni premuto =
 * la selezione di 151 Storage (#r9zr): completato, cestino, rinomina (richieste al PC) nella barra in basso.
 * «Upload material» (#up20): foto di disegni e video del telefono diventano un progetto di PhotoCraft o FilmCraft.
 */
class TascaActivity : AppCompatActivity() {
    private companion object {
        const val ALTA = 110      // altezza dell'anteprima nella scheda, dp
        const val BORDO = 16      // il bordo sinistro (e destro) di ogni schermo, dp: tutto parte da qui (#n8h6: erano 33/44/47 px)
        const val STACCO = 5      // l'aria attorno a ogni scheda, dp: la griglia sporge di tanto e le schede toccano il bordo
        const val OGNI_MS = 60_000L   // con qualcosa in attesa del PC l'elenco si rilegge da solo
    }
    /** L'indice e le richieste: un filo loro, mai dietro alle anteprime (#ap18). */
    private val lavoro = Executors.newSingleThreadExecutor()
    /** Le anteprime: l'ultima chiesta per prima (quelle sullo schermo), e una scheda già scorsa via non si scarica (#ap18).
     *  Quelle già sul telefono hanno un filo loro: non aspettano mai la rete (#n8h6). */
    private fun ultimaPrima(quanti: Int) = java.util.concurrent.ThreadPoolExecutor(quanti, quanti, 0, java.util.concurrent.TimeUnit.MILLISECONDS,
        object : java.util.concurrent.LinkedBlockingDeque<Runnable>() { override fun offer(e: Runnable) = offerFirst(e) },
        java.util.concurrent.ThreadPoolExecutor.DiscardPolicy())   // pagina chiusa: chi arriva tardi si lascia cadere
    private val lavoroDisco = ultimaPrima(2)
    private val lavoroRete = ultimaPrima(BoxEditor.CORSIE)
    /** La ricerca: un filo suo, così la tastiera non aspetta 1858 schede (#n8h6). */
    private val lavoroCerca = Executors.newSingleThreadExecutor()
    private val mano = Handler(Looper.getMainLooper())
    private val volute = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val attese get() = TascaViva.attese
    private val inArrivo get() = TascaViva.inArrivo
    /** Lo schermo «Upload material» (#up20): le cartelle caricate e «+ New upload». */
    private var materiale = false
    private val vista get() = (indice ?: if (inArrivo.isEmpty()) null else TascaDati.Indice(0, emptyList()))
        ?.let { TascaDati.conInArrivo(TascaDati.conAttese(it, attese), inArrivo) }
    /** Le immagini in memoria, contate in byte (le anteprime pixel art si allargano a multipli interi, #vw18). */
    private val miniature = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var indice: TascaDati.Indice? = null
    private var porta: TascaDati.Porta? = null
    private var filtro = TascaDati.Filtro.DAFARE
    /** La ricerca della stanza (#r9zr, come sul PC): resta finché si è nella stessa stanza, si svuota uscendo. */
    private var cerca = ""
    private lateinit var radice: FrameLayout
    private lateinit var stato: TextView
    private val cache by lazy { File(cacheDir, "tasca").apply { mkdirs() } }
    private val salvato by lazy { File(filesDir, "tasca-indice.json") }

    /** Il nome scelto prima di aprire il selettore: sopravvive se Android rifà la pagina dietro (#n8h6: diventava «clip»). */
    private var nomeNuovo = ""
    private val scegliVideo = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) TascaViva.carica(this, nomeNuovo, uris, TascaDati.tipo("FilmCraft")!!); mostraCarico()
    }
    /** Foto di disegni su carta (#r2zh): copie fedeli, si aprono in PhotoCraft. */
    private val scegliDisegni = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) TascaViva.carica(this, nomeNuovo, uris, TascaDati.tipo("PhotoCraft")!!); mostraCarico()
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
        // senza consegna (app reinstallata: la chiave del Keystore va via con lei) nessuno la richiedeva più dalla 0.61:
        // un tocco sulla riga la chiede al PC (tools/box-consegna.py editor <dev>, cavo dentro), come alla prima volta
        stato.setOnClickListener {
            if (BoxEditor.consegna != null) return@setOnClickListener
            stato.text = "Asking the PC for the Box…"
            BoxEditor.consegna(this) { err -> Toast.makeText(this, err ?: "Connected to the Box.", Toast.LENGTH_LONG).show(); aggiorna() }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (scelte.isNotEmpty()) esci() else if (porta != null) { porta = null; mostra() } else if (materiale) { materiale = false; mostra() } else finish()
            }
        })
        indice = runCatching { TascaDati.leggi(salvato.readText()) }.getOrNull()
        TascaViva.avvia(this)
        savedInstanceState?.let(::riprendi)
        mostra()
        aggiorna()
        TascaViva.guarda = guardo
        mostraCarico()
    }

    /** La pagina rifatta da Android (memoria, tema, tablet girato) torna dov'era: stanza, filtro, ricerca, scelte, posto. */
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("nome", nomeNuovo); out.putString("porta", porta?.programma); out.putBoolean("materiale", materiale)
        out.putString("filtro", filtro.name); out.putString("cerca", cerca); out.putStringArrayList("scelte", ArrayList(scelte))
        out.putParcelable("posto", lista?.layoutManager?.onSaveInstanceState())
    }

    private fun riprendi(b: Bundle) {
        nomeNuovo = b.getString("nome").orEmpty(); materiale = b.getBoolean("materiale")
        porta = TascaDati.PORTE.firstOrNull { it.programma == b.getString("porta") }
        filtro = TascaDati.Filtro.entries.firstOrNull { it.name == b.getString("filtro") } ?: TascaDati.Filtro.DAFARE
        cerca = b.getString("cerca").orEmpty(); scelte += b.getStringArrayList("scelte").orEmpty()
        posto = androidx.core.os.BundleCompat.getParcelable(b, "posto", Parcelable::class.java)
    }

    /**
     * Le barre del telefono (ora, icone, gesti) non coprono mai la tasca (#tb19, S24 18/12: il titolo finiva sotto l'ora).
     * Da Android 15 l'app disegna sotto le barre per forza: qui lo fa su ogni telefono (stessa pagina sull'A52s e sul S24)
     * e la radice si scosta di quanto sono alte barre e foro della fotocamera.
     * Sotto si scosta anche della tastiera quando è aperta (#n8h6: dopo una ricerca copriva Complete/Trash/Rename
     * e l'ultima fila dei risultati); prima di Android 11 la sua altezza arriva solo con `adjustResize` (manifest).
     */
    private fun barre() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(radice) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val tastiera = ins.getInsets(WindowInsetsCompat.Type.ime()).bottom
            v.setPadding(b.left, b.top, b.right, maxOf(b.bottom, tastiera))
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun onRestart() { super.onRestart(); aggiorna() }

    /** In background la connessione si chiude: al ritorno una nuova, mai una morta nel sonno (#ap18). */
    override fun onStop() { super.onStop(); mano.removeCallbacks(rileggi); if (!isChangingConfigurations) lavoro.execute { BoxEditor.chiudiTasca() } }

    override fun onDestroy() {
        super.onDestroy()
        if (TascaViva.guarda === guardo) TascaViva.guarda = null
        finestraCarico?.dismiss(); mano.removeCallbacksAndMessages(null)
        lavoroDisco.shutdownNow(); lavoroRete.shutdownNow(); lavoroCerca.shutdownNow(); lavoro.shutdown()
    }

    /** Con la pagina aperta e qualcosa in attesa del PC (un caricamento, una richiesta) l'elenco si rilegge ogni minuto, zitto:
     *  «On its way to the PC» se ne va da solo (#n8h6). Niente in attesa = nessuna lettura. */
    private val rileggi = object : Runnable {
        override fun run() { if (inArrivo.isNotEmpty() || attese.isNotEmpty()) aggiorna(zitto = true); mano.postDelayed(this, OGNI_MS) }
    }
    override fun onStart() { super.onStart(); mano.removeCallbacks(rileggi); mano.postDelayed(rileggi, OGNI_MS) }

    /** L'indice dalla Box (il PC lo rifà ogni pochi minuti); senza rete resta quello di prima. */
    private fun aggiorna(zitto: Boolean = false) {
        if (isDestroyed) return
        if (!zitto) stato.text = "Checking the Box…"
        lavoro.execute {
            val testo = BoxEditor.tasca(this) { b -> b.get("indice.json") }?.toString(Charsets.UTF_8)
            val nuovo = testo?.let { runCatching { TascaDati.leggi(it) }.getOrNull() }
            if (nuovo != null) runCatching { val t = File(filesDir, "tasca-indice.json.${android.os.Process.myPid()}.tmp"); t.writeText(testo); t.renameTo(salvato) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                // lo stesso indice di prima (il PC non l'ha rifatto): niente pagina ridisegnata sotto il dito (#fs18: sfarfallava,
                // e una rinomina appena fatta tornava indietro per un attimo)
                var cambiato = nuovo != null && nuovo.aggiornato != indice?.aggiornato
                // pagina nascosta: le attese si chiudono al ritorno (onRestart rilegge), o un rifiuto si direbbe a nessuno
                if (nuovo != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    val finite = attese.filter { TascaDati.finita(it, nuovo, System.currentTimeMillis()) }
                    if (finite.isNotEmpty()) {
                        attese.removeAll(finite); TascaViva.salvaAttese(this); cambiato = true
                        rifiutate(finite.mapNotNull { TascaDati.rifiuto(it, nuovo) })
                    }
                }
                if (nuovo != null && inArrivo.removeAll { TascaDati.arrivato(it, nuovo, System.currentTimeMillis()) }) TascaViva.salvaInArrivo(this)
                if (cambiato) { indice = nuovo; mostra() } else if (indice == null) mostra()
                stato.text = when {
                    nuovo != null -> TascaDati.aggiornato(nuovo.aggiornato, System.currentTimeMillis())
                    BoxEditor.consegna == null -> "This phone is not connected to the Box. Tap here to connect (cable to the PC)."
                    indice != null -> "Offline: showing what the PC sent last time."
                    else -> "The Box didn't answer" + (BoxEditor.ultimoErrore?.let { ": $it" } ?: ".")
                }
            }
        }
    }

    /** Le richieste che il PC non ha potuto fare: la scheda è tornata com'era, e qui si dice perché. Una volta sola. */
    private fun rifiutate(frasi: List<String>) {
        if (frasi.isNotEmpty()) MaterialAlertDialogBuilder(this).setTitle("Not done").setMessage(frasi.joinToString("\n\n")).setPositiveButton("OK", null).show()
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
    private var posto: Parcelable? = null   // dov'era prima che Android rifacesse la pagina
    /** La selezione come in 151 Storage (#r9zr): gli id delle schede scelte; le schede della stanza che si vede. */
    private val scelte = LinkedHashSet<String>()
    private var mostrate: List<TascaDati.Voce> = emptyList()

    private fun mostra() {
        val dove = lista?.layoutManager?.onSaveInstanceState()?.takeIf { porta?.let { it.programma to filtro } == listaDi } ?: posto
        posto = null
        lista = null; listaDi = null
        val scrive = radice.findViewWithTag<View>("cerca")?.hasFocus() == true   // l'indice nuovo arriva mentre l'utente scrive: il campo resta suo
        radice.removeAllViews()
        (stato.parent as? ViewGroup)?.removeView(stato)
        val p = porta
        if (p != null) libreria(p) else { scelte.clear(); cerca = ""; if (materiale) caricamenti() else casa() }
        if (dove != null) lista?.layoutManager?.onRestoreInstanceState(dove)
        if (scrive) radice.findViewWithTag<EditText>("cerca")?.requestFocus()
    }

    /**
     * Casa: titolo, le sei porte in tre file, «Upload material». Le file si dividono l'altezza che resta (peso 1): la pagina
     * sta sempre in uno schermo e non scorre (#vw18, S24 18/12: «the main screen is scrollable… it can be made more compact»);
     * l'icona prende lo spazio libero della sua scheda, al massimo 96 dp.
     */
    private fun casa() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(BORDO), dp(16), dp(BORDO), dp(12)) }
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
                addView(testo(TascaDati.quanti(conta[d.programma] ?: 0), 14, R.color.accento).apply { gravity = Gravity.CENTER })
                setOnClickListener { porta = d; filtro = TascaDati.Filtro.DAFARE; mostra() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
            griglia.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        col.addView(griglia, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(-dp(6), dp(6), -dp(6), 0) })
        col.addView(MaterialButton(this).apply {
            text = "Upload material"; textSize = 17f; minHeight = dp(56); isAllCaps = false
            setOnClickListener { materiale = true; mostra() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        radice.addView(col)
    }

    /** La riga in alto di una pagina interna: la freccia in un riquadro fermo (dp, non sp), così ‹ e ✕ non muovono la pagina. */
    private fun testata(indietro: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48)
        addView(testo("", 0, R.color.testo).apply { tag = "indietro"; gravity = Gravity.CENTER_VERTICAL or Gravity.START; includeFontPadding = false
            freccia(false); setOnClickListener { indietro() } }, LinearLayout.LayoutParams(dp(40), dp(48)))
    }

    private fun TextView.freccia(esce: Boolean) {
        text = if (esce) "✕" else "‹"; contentDescription = if (esce) "Close the selection" else "Back"
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (esce) 26f else 34f); setPadding(0, 0, 0, if (esce) 0 else dp(4))
    }

    /** La griglia delle schede, col bordo delle schede sul bordo della pagina. */
    private fun RecyclerView.nella(col: LinearLayout) = col.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        .apply { setMargins(-dp(STACCO), 0, -dp(STACCO), 0) })

    private fun libreria(p: TascaDati.Porta) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(BORDO), dp(16), dp(BORDO), 0) }
        // in selezione la testa dice «N selected» e la ‹ diventa la X che ne esce (segnaScelte)
        val testa = testata { if (scelte.isNotEmpty()) esci() else { porta = null; mostra() } }
        testa.addView(ImageView(this).apply { setImageBitmap(icona(p)); tag = "logo" }, LinearLayout.LayoutParams(dp(36), dp(36)))
        testa.addView(testo(p.programma, 24, R.color.testo, true).apply { tag = "titolo"; setPadding(dp(10), 0, 0, 0) })
        col.addView(testa)
        col.addView(stato)
        val chip = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        for (f in TascaDati.Filtro.entries) chip.addView(Chip(this).apply {
            text = f.nome; isCheckable = true; isChecked = f == filtro
            // il filtro scelto è viola d'accento col testo bianco, come sul PC (Stanza.kt); gli altri restano quelli del tema
            val scelto = intArrayOf(android.R.attr.state_checked); val acceso = intArrayOf(android.R.attr.state_enabled)
            chipBackgroundColor = ColorStateList(arrayOf(scelto, intArrayOf()), intArrayOf(colore(R.color.accento), chipBackgroundColor?.getColorForState(acceso, Color.TRANSPARENT) ?: Color.TRANSPARENT))
            setTextColor(ColorStateList(arrayOf(scelto, intArrayOf()), intArrayOf(colore(R.color.bianco), textColors.getColorForState(acceso, colore(R.color.testo)))))
            checkedIconTint = ColorStateList.valueOf(colore(R.color.bianco))
            setOnClickListener { filtro = f; scelte.clear(); mostra() }
        })
        col.addView(chip)
        // la ricerca: filtra a ogni lettera senza rifare la pagina (tastiera e cursore restano); «fatto» chiude la tastiera
        val svuota = testo("✕", 18, R.color.testo_piano).apply { gravity = Gravity.CENTER; contentDescription = "Clear search"; visibility = if (cerca.isEmpty()) View.GONE else View.VISIBLE }
        val campo = EditText(this).apply {
            tag = "cerca"; hint = "Search"; setSingleLine(); imeOptions = EditorInfo.IME_ACTION_DONE
            setText(cerca); setSelection(text.length)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(colore(R.color.testo)); setHintTextColor(colore(R.color.testo_piano))
            background = fondo(colore(R.color.carta), 12); setPadding(dp(14), dp(10), dp(48), dp(10))   // a destra il posto della ✕
            setOnEditorActionListener { v, azione, _ ->
                if (azione != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                chiudiTastiera(v); true
            }
            doAfterTextChanged { s ->
                val q = s?.toString().orEmpty()
                svuota.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                if (q != cerca) { cerca = q; mano.removeCallbacks(cercaAdesso); mano.postDelayed(cercaAdesso, 120) }
            }
        }
        svuota.setOnClickListener { campo.setText("") }
        col.addView(FrameLayout(this).apply {
            addView(campo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(svuota, FrameLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(2), 0, dp(6)) })
        col.addView(testo("", 16, R.color.testo_piano).apply { tag = "vuoto"; visibility = View.GONE; setPadding(0, dp(24), 0, 0) })
        RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@TascaActivity, 2)
            lista = this; listaDi = p.programma to filtro
            // il dito che scorre i risultati chiude la tastiera (il testo cercato resta): copriva metà delle schede
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(r: RecyclerView, come: Int) { if (come == RecyclerView.SCROLL_STATE_DRAGGING && campo.hasFocus()) chiudiTastiera(campo) }
            })
        }.nella(col)
        // la barra della selezione: sotto la griglia, dentro la radice già scostata dalle barre del telefono (#tb19)
        col.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "scelte"; visibility = View.GONE; background = fondo(colore(R.color.carta)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { setMargins(0, dp(6), 0, dp(8)) })
        radice.addView(col)
        filtra(p)
    }

    private fun chiudiTastiera(v: View) { getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0); v.clearFocus() }

    /** Quale filtro è il più nuovo: uno vecchio finito dopo non riscrive la pagina. */
    private var turno = 0
    /** Mentre si scrive: 120 ms dopo l'ultima lettera, contata su un altro filo, stesso risultato di [filtra]. */
    private val cercaAdesso = Runnable {
        val p = porta ?: return@Runnable
        val v = vista; val f = filtro; val q = cerca; val mio = ++turno
        lavoroCerca.execute {
            val voci = v?.let { TascaDati.libreria(it, p.programma, f, q) } ?: emptyList()
            runOnUiThread { if (mio == turno && porta === p && !isDestroyed) metti(voci) }
        }
    }

    /** Le schede della stanza con filtro e ricerca, nella griglia già fatta, subito (pagina appena disegnata). */
    private fun filtra(p: TascaDati.Porta) { turno++; metti(vista?.let { TascaDati.libreria(it, p.programma, filtro, cerca) } ?: emptyList()) }

    private fun metti(voci: List<TascaDati.Voce>) {
        mostrate = voci
        scelte.retainAll(voci.filterNot(TascaDati::soloGuarda).map { it.id }.toSet())   // cestinate, sparite o nascoste dalla ricerca: fuori
        radice.findViewWithTag<TextView>("vuoto")?.apply {
            visibility = if (voci.isEmpty()) View.VISIBLE else View.GONE
            text = when { indice == null -> "Nothing yet: the PC hasn't sent your projects."; else -> TascaDati.niente(cerca, filtro, if (voci.isNotEmpty() || cerca.isBlank() || filtro == TascaDati.Filtro.TUTTI) 0
                else vista?.let { i -> porta?.let { TascaDati.libreria(i, it.programma, TascaDati.Filtro.TUTTI, cerca).size } } ?: 0) }
        }
        // le schede già fatte si riusano: rifarle tutte a ogni lettera perdeva fotogrammi (#n8h6); elenco uguale = niente da rifare
        val a = lista?.adapter as? Schede
        if (a == null) { volute.clear(); lista?.adapter = Schede(voci) }
        else if (a.voci != voci) { volute.clear(); a.voci = voci; a.notifyDataSetChanged(); lista?.scrollToPosition(0) }
        segnaScelte()
    }

    /** Tieni premuto (o tocco a selezione aperta): la scheda entra o esce. Godot non si sceglie (solo da guardare). */
    private fun scegli(x: TascaDati.Voce) {
        if (TascaDati.soloGuarda(x)) return
        if (!scelte.remove(x.id)) scelte += x.id
        lista?.adapter?.let { it.notifyItemRangeChanged(0, it.itemCount, "segni") }   // le caselle compaiono o spariscono su tutte
        segnaScelte()
    }

    private fun esci() { scelte.clear(); lista?.adapter?.let { it.notifyItemRangeChanged(0, it.itemCount, "segni") }; segnaScelte() }

    /** Testa e barra secondo la selezione, come MainBarra.renderSelBar di 151 Storage: «N selected», la X, le azioni in basso. */
    private fun segnaScelte() {
        val n = scelte.size
        val sel = mostrate.filter { it.id in scelte }
        radice.findViewWithTag<TextView>("indietro")?.freccia(n > 0)
        radice.findViewWithTag<View>("logo")?.visibility = if (n > 0) View.GONE else View.VISIBLE
        radice.findViewWithTag<TextView>("titolo")?.text = if (n > 0) "$n selected" else porta?.programma
        val barra = radice.findViewWithTag<LinearLayout>("scelte") ?: return
        barra.removeAllViews(); barra.visibility = if (n > 0) View.VISIBLE else View.GONE
        if (n == 0) return
        fun azione(s: String, fai: () -> Unit) = barra.addView(MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = s; textSize = 15f; isAllCaps = false; maxLines = 1; setTextColor(colore(R.color.testo)); setOnClickListener { fai() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        val fatti = sel.all { it.completato }   // tutti già fatti → «To do»; se no, tutti completati
        // una parola per bottone: tre ci stanno senza tagliarsi (A52s 20/12: «Mark / Move to / Rename»)
        azione(if (fatti) "To do" else "Complete") {
            val ok = if (fatti) "marked as to do." else "marked completed."
            chiedi(sel.map { attesa("completato", it, si = !fatti) }, if (n == 1) ok.replaceFirstChar { it.uppercase() } else "$n projects $ok")
        }
        azione("Trash") { cestina(sel) }
        if (n == 1) azione("Rename") { rinomina(sel[0]) }   // rinomina: solo con una scheda sola
    }

    private fun cestina(sel: List<TascaDati.Voce>) {
        MaterialAlertDialogBuilder(this).setTitle(if (sel.size == 1) "Move “${sel[0].nome}” to the Trash?" else "Move ${sel.size} projects to the Trash?")
            .setMessage("You can restore ${if (sel.size == 1) "it" else "them"} from the Trash in 151 Storage for 30 days.")
            .setPositiveButton("Move to Trash") { _, _ ->
                chiedi(sel.map { attesa("cestina", it) }, if (sel.size == 1) "Moved to the Trash." else "${sel.size} projects moved to the Trash.")
            }.setNegativeButton("Cancel", null).show()
    }

    private inner class Schede(var voci: List<TascaDati.Voce>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = voci.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val v = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(STACCO), dp(STACCO), dp(STACCO), dp(STACCO)) }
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
            if (TascaDati.soloGuarda(x)) v.setOnLongClickListener(null) else v.setOnLongClickListener { scegli(x); true }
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
            visibility = if (scelte.isNotEmpty() && !TascaDati.soloGuarda(x)) View.VISIBLE else View.GONE
            text = if (on) "✓" else ""
            background = (if (on) fondo(colore(R.color.accento), 6) else fondo(colore(R.color.velo_etichetta), 6).apply { setStroke(dp(2), colore(R.color.bianco)) })
        }
        v.foreground = if (on) GradientDrawable().apply { setStroke(dp(3), colore(R.color.accento)); cornerRadius = dp(14).toFloat() } else null
    }

    /** L'interno di una scheda in px: metà della pagina meno margini, alta [ALTA] dp. */
    private fun scheda(): Pair<Int, Int> {
        val largo = (radice.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) - radice.paddingLeft - radice.paddingRight
        return ((largo - 2 * dp(BORDO) + 2 * dp(STACCO)) / 2 - 2 * dp(STACCO)) to dp(ALTA)
    }

    /** La miniatura: memoria → disco → Box (una volta). Chi è scorso via prima del suo turno non si legge né si scarica. */
    private fun miniatura(x: TascaDati.Voce, fatto: (Bitmap?) -> Unit) {
        val nome = x.anteprima ?: return fatto(porta?.let { icona(it) })
        miniature.get(nome)?.let { return fatto(it) }
        val f = File(cache, "a-$nome")
        fun disegna() {
            // prima la misura, poi i punti: un'anteprima enorme (4082×11962 = 195 MB) si apre già ridotta, non chiude l'app (#n8h6)
            val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (f.isFile) BitmapFactory.decodeFile(f.path, m)
            val leggi = BitmapFactory.Options().apply { inSampleSize = TascaDati.unoOgni(m.outWidth, m.outHeight) }
            val b = (if (f.isFile) runCatching { BitmapFactory.decodeFile(f.path, leggi) }.getOrNull() else null)?.let { o ->
                val (w, h) = TascaDati.misuraAnteprima(o.width, o.height, scheda().first, scheda().second, x.programma)
                if (w == o.width && h == o.height) o else Bitmap.createScaledBitmap(o, w, h, false)   // false = pixel netti
            }
            b?.let { miniature.put(nome, it) }
            runOnUiThread { if (!isDestroyed) fatto(b ?: porta?.let { icona(it) }) }
        }
        lavoroDisco.execute {
            if (x.id !in volute) return@execute
            if (f.isFile) { disegna(); return@execute }
            lavoroRete.execute {
                if (x.id !in volute) return@execute   // la scaricherà chi la rivede
                if (!f.isFile) BoxEditor.anteprima(this, nome)?.let { byte ->
                    val t = File(cache, ".a-$nome.${Thread.currentThread().id}.part"); t.writeBytes(byte); t.renameTo(f) }
                disegna()
            }
        }
    }

    private fun apri(x: TascaDati.Voce) {
        val tipo = TascaDati.visore(x)
        if (tipo == null) { Toast.makeText(this, TascaDati.perche(x), Toast.LENGTH_LONG).show(); return }
        startActivity(Intent(this, VisoreActivity::class.java).putExtra("copia", x.copia).putExtra("nome", x.nome).putExtra("tipo", tipo))
    }

    private fun rinomina(x: TascaDati.Voce) {
        val campo = EditText(this).apply { setText(x.nome); setSelection(text.length); setSingleLine() }
        val d = MaterialAlertDialogBuilder(this).setTitle("Rename").setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(campo) })
            .setPositiveButton("Rename") { _, _ ->
                val n = campo.text.toString()
                if (!TascaDati.nomeBuono(n)) Toast.makeText(this, "That name can't be used.", Toast.LENGTH_SHORT).show()
                else chiedi(listOf(attesa("rinomina", x, n)), "Renamed.")
            }.setNegativeButton("Cancel", null).create()
        conTastiera(d, campo)
    }

    /** Una finestra che serve a scrivere si apre con la tastiera su e il cursore nel campo. */
    private fun conTastiera(d: AlertDialog, campo: EditText) {
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        campo.requestFocus(); d.show()
    }

    /** Una richiesta su una scheda, col nome del file che la porterà al PC: con quello tornerà il suo esito. */
    private fun attesa(tipo: String, x: TascaDati.Voce, nuovo: String = "", si: Boolean = false) = TascaDati.Attesa(tipo, x.rel, nuovo, si, x.nome,
        TascaDati.nomeAzione(System.currentTimeMillis(), java.util.UUID.randomUUID().toString().take(8)))

    /** Le richieste al PC, una per scheda: vere sullo schermo SUBITO (#ap18), poi scritte nella tasca in un giro solo sul
     *  filo [lavoro], un Toast per tutte; il PC le fa entro pochi minuti. La selezione si chiude. La Box non risponde →
     *  le schede non scritte tornano com'erano e lo si dice. */
    private fun chiedi(lotto: List<TascaDati.Attesa>, ok: String) {
        attese += lotto; scelte.clear(); mostra()
        lavoro.execute {
            val perse = lotto.filterNot { a ->
                BoxEditor.tasca(this) { b -> b.putAtomic("azioni/${a.file}", TascaDati.json(a).toByteArray()); true } == true
            }
            runOnUiThread {
                attese -= perse.toSet()   // anche se la pagina non c'è più: le attese le sopravvivono (TascaViva)
                (lotto - perse.toSet()).forEach { it.scritta = true }; TascaViva.salvaAttese(this)
                if (isDestroyed) return@runOnUiThread
                val tante = lotto.size > 1
                if (perse.isEmpty()) Toast.makeText(this, "$ok The PC applies ${if (tante) "them" else "it"} in a few minutes.", Toast.LENGTH_SHORT).show()
                else {
                    mostra()
                    Toast.makeText(this, if (perse.size == lotto.size) "The Box didn't answer: nothing changed."
                        else "The Box didn't answer: ${perse.size} of ${lotto.size} projects didn't change.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /**
     * «Upload material» (#up20, 20/12: «I see the list of folders containing material and I can add a new one, choose
     * what app it's gonna be for… give it a name and choose the material»): le cartelle caricate, la più nuova in alto, e
     * «+ New upload» in basso dove arriva il pollice. Tocco su una cartella = la sua stanza, già cercata sul suo nome.
     */
    private fun caricamenti() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(BORDO), dp(16), dp(BORDO), 0) }
        val testa = testata { materiale = false; mostra() }
        testa.addView(testo("Material", 24, R.color.testo, true))
        col.addView(testa)
        col.addView(stato)
        val tutti = vista?.let { TascaDati.caricamenti(it) } ?: emptyList()
        col.addView(testo(if (tutti.isEmpty()) "Nothing uploaded yet.\nDrawings land in PhotoCraft, videos in FilmCraft." else
            "Uploads from this phone, in Material › Uploads on the Box.", 14, R.color.testo_piano).apply { setPadding(0, dp(6), 0, dp(10)) })
        RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@TascaActivity, 2)
            adapter = SchedeCaricamenti(tutti)
        }.nella(col)
        col.addView(MaterialButton(this).apply {
            text = "+ New upload"; textSize = 17f; minHeight = dp(56); isAllCaps = false
            setOnClickListener { nuovoCaricamento() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(6), 0, dp(12)) })
        radice.addView(col)
    }

    private inner class SchedeCaricamenti(val voci: List<TascaDati.Caricamento>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = voci.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val v = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(STACCO), dp(STACCO), dp(STACCO), dp(STACCO)) }
                background = fondo(colore(R.color.carta), 14); clipToOutline = true
            }
            v.addView(ImageView(parent.context).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE; setBackgroundColor(colore(R.color.riga)); tag = "img" },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ALTA)))
            v.addView(testo("", 15, R.color.testo, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(10), dp(8), dp(10), 0); tag = "nome" })
            v.addView(testo("", 12, R.color.testo_piano).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(10), 0, dp(10), 0); tag = "riga" })
            v.addView(testo("", 12, R.color.accento).apply { maxLines = 1; setPadding(dp(10), 0, dp(10), dp(8)); tag = "stato" })
            return object : RecyclerView.ViewHolder(v) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val c = voci[i]; val v = h.itemView
            v.findViewWithTag<TextView>("nome").text = c.nome
            v.findViewWithTag<TextView>("riga").text = TascaDati.riga(c)
            v.findViewWithTag<TextView>("stato").text = if (c.inArrivo) "On its way to the PC" else SimpleDateFormat("d MMM, HH:mm").format(Date(c.quando))
            val img = v.findViewWithTag<ImageView>("img")
            img.setImageBitmap(null); img.setTag(R.id.voce, c.cartella)
            val finta = TascaDati.Voce(c.cartella, "x", c.programma, c.nome, "", false, c.quando, null, c.anteprima)
            volute.add(finta.id)
            miniatura(finta) { b -> if (img.getTag(R.id.voce) == c.cartella) img.setImageBitmap(b ?: TascaDati.PORTE.firstOrNull { it.programma == c.programma }?.let { icona(it) }) }
            v.setOnClickListener {
                if (c.inArrivo) { Toast.makeText(this@TascaActivity, "On its way to the PC: it shows in ${c.programma} in a few minutes.", Toast.LENGTH_LONG).show(); return@setOnClickListener }
                porta = TascaDati.PORTE.firstOrNull { it.programma == c.programma } ?: return@setOnClickListener
                filtro = TascaDati.Filtro.TUTTI; cerca = c.nome; mostra()
            }
        }
    }

    /** «+ New upload»: il nome, poi per cosa è (una scheda grande per tipo); il tipo apre il selettore giusto. */
    private fun nuovoCaricamento() {
        val campo = EditText(this).apply {
            hint = "Name"; setSingleLine(); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); setTextColor(colore(R.color.testo)); setHintTextColor(colore(R.color.testo_piano))
            background = fondo(colore(R.color.riga), 12); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)); addView(campo) }
        val d = MaterialAlertDialogBuilder(this).setTitle("New upload").setView(box).setNegativeButton("Cancel", null).create()
        for (t in TascaDati.TIPI) box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = fondo(colore(R.color.riga), 14); setPadding(dp(12), dp(12), dp(14), dp(12))
            addView(ImageView(this@TascaActivity).apply { setImageBitmap(TascaDati.PORTE.firstOrNull { it.programma == t.programma }?.let { icona(it) }) }, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(LinearLayout(this@TascaActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(testo("${t.titolo} · ${t.programma}", 17, R.color.testo, true))
                addView(testo(t.spiega, 13, R.color.testo_piano))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            setOnClickListener {
                val n = campo.text.toString().trim()
                if (!TascaDati.nomeBuono(n)) { campo.error = "Give it a name first"; campo.requestFocus(); return@setOnClickListener }
                nomeNuovo = n; d.dismiss()
                if (t.disegni) scegliDisegni.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else scegliVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        conTastiera(d, campo)
    }

    private val guardo: () -> Unit = { mostraCarico() }
    private var finestraCarico: AlertDialog? = null
    private var barraCarico: ProgressBar? = null
    private var scrittaCarico: TextView? = null

    /** Il caricamento che c'è ([TascaViva]): la finestra coi MB finché va, poi com'è finita (una volta sola). */
    private fun mostraCarico() {
        val c = TascaViva.carico ?: return
        if (isFinishing || isDestroyed) return
        val e = c.esito
        if (e == null) {
            if (finestraCarico == null) {
                val barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
                val scritta = testo("Starting…", 14, R.color.testo_piano)
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), dp(16)); keepScreenOn = true; addView(barra); addView(scritta) }
                barraCarico = barra; scrittaCarico = scritta
                finestraCarico = MaterialAlertDialogBuilder(this).setTitle("Uploading ${c.quante} ${c.cosa}").setView(box).setCancelable(false).show()
            }
            if (c.fatto > 0) { barraCarico?.progress = (c.fatto * 1000 / c.tot).toInt(); scrittaCarico?.text = "${c.fatto / 1_048_576} of ${c.tot / 1_048_576} MB" }
            return
        }
        TascaViva.carico = null
        finestraCarico?.dismiss(); finestraCarico = null
        // il caricamento arrivato sulla Box si vede SUBITO fra i caricamenti (#dnh8, #up20), con la foto come anteprima
        if (e.errore == null) { porta = null; materiale = true; mostra() }
        MaterialAlertDialogBuilder(this).setTitle(if (e.errore == null) "Uploaded" else "Not finished")
            .setMessage(e.errore?.let { "$it\n\n${e.caricate} of ${c.quante} ${c.cosa} arrived. Try again: all of them are sent again." }
                ?: "«${c.nome}» is in Material. In a few minutes it shows in ${c.tipo.programma} on the PC" + (if (!c.tipo.disegni) ", under To do." else if (e.girate > 0) ", as a full-size JPEG." else ", as an exact copy."))
            .setPositiveButton("OK", null).show()
    }
}
