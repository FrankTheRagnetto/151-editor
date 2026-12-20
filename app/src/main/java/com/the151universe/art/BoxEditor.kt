package com.the151universe.art

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.the151universe.box.BoxFile
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** La Box del telefono: la consegna dal PC (una volta, in cassaforte) e la tasca `<casa>/tasca`.
 *  L'unico posto dove l'app apre la rete (muro in tools/test.sh). */
object BoxEditor {
    private const val K = "consegna"

    private val filo = Executors.newSingleThreadExecutor()
    private val schermo by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var caricata = false
    @Volatile var consegna: ReteBox.Consegna? = null; private set
    @Volatile var ultimoErrore: String? = null; private set
    private var boxTasca: BoxFile? = null
    /** Giusta (fair): chi aspetta entra in ordine, così l'indice e le richieste non restano dietro a 90 anteprime. */
    private val chiaveTasca = java.util.concurrent.locks.ReentrantLock(true)
    private var usataAlle = 0L
    /** Una connessione ferma da più di così non si riusa: dopo il sonno del telefono può essere morta senza saperlo, e una
     *  richiesta su una connessione morta aspetta ~40 s prima che il keepalive la chiuda («Checking» fisso). */
    const val FRESCA_MS = 15_000L

    /** Legge la consegna dalla cassaforte, una volta (sul filo). La chiama la tasca all'avvio. */
    fun avvia(ctx: Context) {
        val app = ctx.applicationContext
        filo.execute { carica(app) }
    }

    /** Una volta sola, e chi arriva mentre sta leggendo ASPETTA: prima «caricata» diventava vera prima della consegna,
     *  e la tasca aperta subito trovava la consegna vuota («SENZA_BOX» al primo avvio). */
    @Synchronized private fun carica(app: Context) {
        if (caricata) return
        usa(try { Cassaforte(app).leggi(K) } catch (_: RuntimeException) { null })
        caricata = true
    }

    private fun usa(testo: String?) {
        chiudiTasca()
        consegna = null
        ReteBox.consegnata(null)
        if (testo == null) return
        consegna = try { ReteBox.valida(mappa(JSONObject(testo))) } catch (_: Exception) { null }
        ReteBox.consegnata(consegna?.host)
    }

    private fun mappa(o: JSONObject): Map<String, Any?> = o.keys().asSequence().associateWith { o.opt(it) }

    /**
     * La tasca: `<casa del sotto-account>/tasca`, che il PC riempie (indice, copie, anteprime) e da cui prende
     * le richieste del telefono. Bloccante, mai sul thread principale; una connessione sua. null = nessuna Box o errore.
     */
    fun <T> tasca(ctx: Context, lavoro: (BoxFile) -> T): T? {
        val app = ctx.applicationContext
        if (!caricata) synchronized(this) { carica(app) }
        chiaveTasca.lock()
        try {
            val c = consegna ?: throw IOException("SENZA_BOX")
            if (!ReteBox.puo(c.host, c.porta)) throw IOException("SENZA_BOX")
            if (System.currentTimeMillis() - usataAlle > FRESCA_MS) { boxTasca?.close(); boxTasca = null }
            val b = boxTasca ?: BoxFile(c.host, c.porta, if (c.porta == 23 && ReteBox.puo(c.host, 22)) 22 else 0,
                c.utente, c.chiave, c.noti, (if (c.base.isEmpty()) "" else c.base + "/") + "tasca").also { boxTasca = it }
            return lavoro(b).also { usataAlle = System.currentTimeMillis() }
        } catch (e: Exception) { ultimoErrore = e.message; boxTasca?.close(); boxTasca = null; return null }
        finally { chiaveTasca.unlock() }
    }

    /** La tasca va in background: la connessione si chiude (al ritorno se ne apre una nuova). Bloccante: mai sullo schermo. */
    fun chiudiTasca() {
        chiaveTasca.lock()
        try { boxTasca?.close(); boxTasca = null } finally { chiaveTasca.unlock() }
    }

    /** Prende la consegna UNA volta dal PC (cavo + adb reverse, vedi ReteBox). fatto(null) = riuscita, se no la frase. */
    fun consegna(ctx: Context, fatto: (String?) -> Unit) {
        val app = ctx.applicationContext
        filo.execute {
            carica(app)
            val r: String? = try {
                if (!ReteBox.consegnaPuo(ReteBox.URL_CONSEGNA)) throw IOException("url")
                val h = URL(ReteBox.URL_CONSEGNA).openConnection() as HttpURLConnection
                val testo = try {
                    h.connectTimeout = 4000; h.readTimeout = 6000
                    h.instanceFollowRedirects = false; h.useCaches = false
                    if (h.responseCode != 200) throw IOException("code")
                    h.inputStream.use { i ->
                        val b = ByteArrayOutputStream(); val buf = ByteArray(8192)
                        while (true) { val n = i.read(buf); if (n <= 0) break; b.write(buf, 0, n); if (b.size() > 64 * 1024) throw IOException("too big") }
                        b.toString("UTF-8")
                    }
                } finally { h.disconnect() }
                try { ReteBox.valida(mappa(JSONObject(testo))) } catch (_: Exception) { throw IllegalStateException("not for the Editor") }
                Cassaforte(app).scrivi(K, testo)
                usa(testo)
                android.util.Log.i("151Box", "consegnato")
                null
            } catch (_: IllegalStateException) { "The delivery from the PC is not for the Editor, or the phone's keystore is not answering."
            } catch (_: Exception) { "Start the delivery on the PC first, with the cable in." }
            schermo.post { fatto(r) }
        }
    }
}
