package com.the151universe.art

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * Ciò che deve vivere più a lungo dello schermo (#n8h6): se Android rifà la pagina (memoria, tema, tablet girato) un
 * caricamento continua e la pagina nuova lo ritrova, e una richiesta appena fatta non torna indietro.
 * Si tocca solo dal filo dello schermo; il caricamento gira sul suo.
 */
object TascaViva {
    private val schermo by lazy { Handler(Looper.getMainLooper()) }
    private val filo by lazy { Executors.newSingleThreadExecutor() }

    /** Richieste già vere sullo schermo, finché il PC non dice com'è finita (TascaDati.Attesa); sul disco: vivono oltre l'app. */
    val attese = ArrayList<TascaDati.Attesa>()
    /** Materiale caricato che il PC non ha ancora in indice: si vede subito in «Upload material» e nella sua stanza (#dnh8, #up20). */
    val inArrivo = ArrayList<TascaDati.InArrivo>()
    private var letti = false
    private const val IN_ARRIVO = "disegni-in-arrivo.json"
    private const val ATTESE = "richieste-in-attesa.json"

    fun avvia(ctx: Context) {
        if (letti) return
        letti = true
        runCatching { inArrivo += TascaDati.leggiInArrivo(File(ctx.filesDir, IN_ARRIVO).readText()) }
        runCatching { attese += TascaDati.leggiAttese(File(ctx.filesDir, ATTESE).readText()) }
    }

    fun salvaInArrivo(ctx: Context) = salva(ctx, IN_ARRIVO, TascaDati.jsonInArrivo(inArrivo))
    fun salvaAttese(ctx: Context) = salva(ctx, ATTESE, TascaDati.jsonAttese(attese))
    private fun salva(ctx: Context, nome: String, testo: String) = runCatching {
        val t = File(ctx.filesDir, "$nome.${android.os.Process.myPid()}.tmp"); t.writeText(testo); t.renameTo(File(ctx.filesDir, nome))
    }

    /** Un caricamento: [esito] null = in corso; resta qui finché una pagina non ne ha detto la fine. */
    class Carico(val nome: String, val quante: Int, val tipo: TascaDati.Tipo) {
        var fatto = 0L; var tot = 1L; var esito: TascaCarica.Esito? = null
        val cosa get() = if (quante == 1) tipo.pezzo else tipo.pezzi
    }
    var carico: Carico? = null
    /** La pagina che c'è adesso, avvisata a ogni passo. */
    var guarda: (() -> Unit)? = null

    fun carica(ctx: Context, nome: String, uris: List<Uri>, tipo: TascaDati.Tipo) {
        if (carico?.esito == null && carico != null) return   // uno per volta (la finestra lo impedisce già)
        val app = ctx.applicationContext
        val c = Carico(nome, uris.size, tipo); carico = c
        filo.execute {
            var ultimo = 0L
            val inizio = System.currentTimeMillis()
            val e = TascaCarica.carica(app, nome, uris, tipo.disegni, tipo.programma) { fatto, tot ->
                val t = System.currentTimeMillis()
                if (t - ultimo > 200) { ultimo = t; schermo.post { c.fatto = minOf(fatto, tot); c.tot = tot; guarda?.invoke() } }
            }
            val a = if (e.errore == null) TascaDati.InArrivo(TascaDati.nomeFile(nome), inizio, uris.size,
                FotoTelefono.miniatura(app, uris[0], "arrivo-$inizio.png"), tipo.programma, e.cartella) else null
            schermo.post {
                if (a != null) { inArrivo += a; salvaInArrivo(app) }
                c.esito = e; guarda?.invoke()
            }
        }
    }
}
