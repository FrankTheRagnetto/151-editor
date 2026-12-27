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

/** La Box del telefono (#ta01, #ph18): la consegna dal PC (una volta, in cassaforte) e la tasca `<casa>/tasca`.
 *  L'unico posto dove l'app apre la rete (muro in tools/test.sh). */
object BoxEditor {
    private const val K = "consegna"

    private val filo = Executors.newSingleThreadExecutor()
    private val schermo by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var caricata = false
    @Volatile var consegna: ReteBox.Consegna? = null; private set
    @Volatile var ultimoErrore: String? = null; private set
    /** Una connessione alla Box, usata da uno per volta. Chiave giusta (fair): chi aspetta entra in ordine, così l'indice e le
     *  richieste non restano dietro a 90 anteprime (#ap18). */
    private class Corsia {
        val chiave = java.util.concurrent.locks.ReentrantLock(true)
        var box: BoxFile? = null
        var usataAlle = 0L
        @Volatile var fermaFino = 0L
    }
    /** Quante anteprime insieme: una alla volta riempiva una pagina in 4-5 s (#n8h6). Poche: la Box rifiuta chi ne apre troppe. */
    const val CORSIE = 3
    /** La prima è di tutti (indice, richieste, visore), le altre si aprono solo per le anteprime. */
    private val corsie = List(CORSIE) { Corsia() }
    /** Una connessione ferma da più di così non si riusa: dopo il sonno del telefono può essere morta senza saperlo, e una
     *  richiesta su una connessione morta aspetta ~40 s prima che il keepalive la chiuda (S24 18/12, «Checking» fisso, #ap18). */
    const val FRESCA_MS = 15_000L

    /** Legge la consegna dalla cassaforte, una volta (sul filo). La chiama la tasca all'avvio. */
    fun avvia(ctx: Context) {
        val app = ctx.applicationContext
        filo.execute { carica(app) }
    }

    /** Una volta sola, e chi arriva mentre sta leggendo ASPETTA: prima «caricata» diventava vera prima della consegna,
     *  e la tasca aperta subito trovava la consegna vuota («SENZA_BOX» al primo avvio, S24 18/12). */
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
     * La tasca (#ph18): `<casa del sotto-account>/tasca`, che il PC riempie (indice, copie, anteprime) e da cui prende
     * le richieste del telefono. Bloccante, mai sul thread principale; una connessione sua. null = nessuna Box o errore.
     */
    fun <T> tasca(ctx: Context, lavoro: (BoxFile) -> T): T? =
        su(ctx, corsie[0], lavoro).getOrElse { ultimoErrore = it.message; null }

    /** Un'anteprima, sulla prima connessione libera. Una in più che la Box rifiuta riposa 30 s e l'anteprima passa dalla prima. */
    fun anteprima(ctx: Context, nome: String): ByteArray? {
        val adesso = System.currentTimeMillis()
        val k = corsie.firstOrNull { it.fermaFino < adesso && !it.chiave.isLocked } ?: corsie[0]
        val r = su(ctx, k) { it.get("anteprime/$nome") }
        if (r.isSuccess || k === corsie[0]) return r.getOrNull()
        k.fermaFino = System.currentTimeMillis() + 30_000
        return tasca(ctx) { it.get("anteprime/$nome") }
    }

    private fun <T> su(ctx: Context, k: Corsia, lavoro: (BoxFile) -> T): Result<T> {
        val app = ctx.applicationContext
        if (!caricata) synchronized(this) { carica(app) }
        k.chiave.lock()
        try {
            val c = consegna ?: throw IOException("SENZA_BOX")
            if (!ReteBox.puo(c.host, c.porta)) throw IOException("SENZA_BOX")
            if (System.currentTimeMillis() - k.usataAlle > FRESCA_MS) { k.box?.close(); k.box = null }
            val b = k.box ?: BoxFile(c.host, c.porta, ReteBox.riserva(c),
                c.utente, c.chiave, c.noti, (if (c.base.isEmpty()) "" else c.base + "/") + "tasca").also { k.box = it }
            return Result.success(lavoro(b).also { k.usataAlle = System.currentTimeMillis() })
        } catch (e: Exception) { k.box?.close(); k.box = null; return Result.failure(e) }
        finally { k.chiave.unlock() }
    }

    /** La tasca va in background: le connessioni si chiudono (al ritorno se ne aprono di nuove). Bloccante: mai sullo schermo.
     *  Una corsia di anteprime ancora occupata non si aspetta (l'indice al ritorno le starebbe dietro): la chiude [FRESCA_MS]. */
    fun chiudiTasca() {
        for ((i, k) in corsie.withIndex()) {
            if (i == 0) k.chiave.lock() else if (!k.chiave.tryLock()) continue
            try { k.box?.close(); k.box = null } finally { k.chiave.unlock() }
        }
    }

    /** Prende la consegna UNA volta dal PC (cavo + tools/box-consegna.py editor <dev>). fatto(null) = riuscita, se no la frase. */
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
