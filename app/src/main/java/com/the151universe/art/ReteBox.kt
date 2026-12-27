package com.the151universe.art

/**
 * Il muro della rete dell'Editor (#ta01, 01/12/2026), come Rete.java di 151 Health.
 *
 *  1. Prima della consegna NESSUN indirizzo è buono: l'Editor non apre una connessione.
 *  2. La consegna si prende UNA volta e solo da [URL_CONSEGNA] (il PC via cavo, `adb reverse`, tools/box-consegna.py
 *     di 151-health: `editor <dev>` → porta 47152, percorso /editor-setup).
 *  3. Dopo: solo l'host consegnato, porta 23 o la riserva 22 (SFTP, impronta fissa in BoxFile).
 *
 * Kotlin puro (niente android.*): si prova sul PC (ReteBoxTest).
 */
object ReteBox {
    const val PORTA_CONSEGNA = 47152
    const val URL_CONSEGNA = "http://127.0.0.1:$PORTA_CONSEGNA/editor-setup"

    @Volatile private var consegnata: String? = null

    /** L'host della Box arrivato con la consegna; null = nessuna consegna, nessuna Box. */
    fun consegnata(host: String?) { consegnata = host?.takeIf { it.isNotEmpty() }?.lowercase() }

    /** Vero solo per l'host consegnato, porta 23 o 22. */
    fun puo(host: String?, porta: Int): Boolean {
        val b = consegnata ?: return false
        if (host == null || (porta != 23 && porta != 22)) return false
        return b == host.lowercase()
    }

    /** La porta di riserva (23 bloccata da un operatore mobile → 22); 0 = nessuna. Una regola sola per guardare e caricare. */
    fun riserva(c: Consegna): Int = if (c.porta == 23 && puo(c.host, 22)) 22 else 0

    fun consegnaPuo(url: String?): Boolean = url == URL_CONSEGNA

    /** La consegna, già controllata. Nessun campo si stampa mai (dentro c'è la chiave). */
    class Consegna(val host: String, val porta: Int, val utente: String, val base: String,
                   val chiave: String, val noti: String, val dev: String, val dir: String) {
        override fun toString() = "Consegna(dev=$dev, dir=$dir)"
    }

    private val DEV = Regex("[a-z0-9-]{1,32}")

    /** I campi del JSON di box-consegna.py (letti con org.json da chi chiama); rotta → eccezione. */
    fun valida(c: Map<String, Any?>): Consegna {
        fun s(k: String) = (c[k] as? String) ?: throw IllegalArgumentException(k)
        if (c["app"] != "editor") throw IllegalArgumentException("not for the Editor")
        val host = s("host")
        val porta = (c["port"] as? Number)?.toInt() ?: throw IllegalArgumentException("port")
        if (host.isEmpty() || !Regex("[A-Za-z0-9.-]{1,253}").matches(host) || (porta != 23 && porta != 22)) throw IllegalArgumentException("host")
        val utente = s("user"); if (utente.isEmpty()) throw IllegalArgumentException("user")
        val chiave = s("key"); if (!chiave.contains("PRIVATE KEY")) throw IllegalArgumentException("key")
        val noti = s("known"); if (noti.isBlank()) throw IllegalArgumentException("known")
        val dev = s("dev"); if (!DEV.matches(dev)) throw IllegalArgumentException("dev")
        val dir = s("dir"); if (dir != "prova" && dir != "dati") throw IllegalArgumentException("dir")
        val base = ((c["base"] as? String) ?: "").trim('/')
        if (base.isNotEmpty() && !com.the151universe.box.BoxFile.sicuro(base)) throw IllegalArgumentException("base")
        return Consegna(host, porta, utente, base, chiave, noti, dev, dir)
    }
}
