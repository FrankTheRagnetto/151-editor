package com.the151universe.art.pc

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject
import java.io.File

/** La misura della fluidità (#fs18): `pc --misura <out.json>` apre la porta, gira da sola fra le stanze come una mano
 *  (Home → stanza → Home, due giri, subito dopo l'apertura mentre la Box si rilegge), conta i fotogrammi e i blocchi, scrive i numeri ed esce.
 *  Un fotogramma che tarda più di 50 ms è un blocco (si vede: la pagina si ferma). */
object Misura {
    var uscita: File? = null; private set
    val attiva get() = uscita != null
    /** `--stanza <nome>`: si apre già dentro quella porta (per le foto delle prove, tools/foto-pc.sh: niente clic finti). */
    var stanzaIniziale: Programma? = null; private set
    fun da(args: Array<String>) {
        args.indexOf("--misura").takeIf { it >= 0 }?.let { uscita = File(args.getOrElse(it + 1) { "/tmp/editor-misura.json" }) }
        args.indexOf("--stanza").takeIf { it >= 0 }?.let { i -> stanzaIniziale = PORTE.firstOrNull { it.nome.equals(args.getOrNull(i + 1), true) || it.stanza.equals(args.getOrNull(i + 1), true) } }
    }

    /** Riassunto di una serie di intervalli fra fotogrammi (ms). */
    fun riassunto(ms: List<Double>): JSONObject {
        val s = ms.sorted()
        fun q(p: Double) = if (s.isEmpty()) 0.0 else s[((s.size - 1) * p).toInt()]
        return JSONObject().put("fotogrammi", ms.size).put("p50_ms", "%.1f".format(q(0.5)).toDouble())
            .put("p95_ms", "%.1f".format(q(0.95)).toDouble()).put("max_ms", "%.1f".format(s.lastOrNull() ?: 0.0).toDouble())
            .put("blocchi_50ms", ms.count { it > 50 }).put("ms_bloccati", ms.filter { it > 50 }.sum().toLong())
            .put("persi_16ms", ms.sumOf { maxOf(0, (it / 16.7).toInt() - 1) })
    }

    @Composable
    fun Pilota(vai: (Programma?) -> Unit) {
        val apertura = ArrayList<Double>(); val giro = ArrayList<Double>(); val secondo = ArrayList<Double>()   // secondo giro: tutto già caricato una volta
        var fase = apertura; val dove = ArrayList<String>(); var qui = "apertura"
        LaunchedEffect(Unit) {
            var prima = 0L
            while (isActive) withFrameNanos { t -> if (prima != 0L) { val d = (t - prima) / 1e6; fase.add(d); if (fase === secondo) giro.add(d); if (d > 50) dove += "$qui:${d.toInt()}" }; prima = t }
        }
        LaunchedEffect(Unit) {
            delay(3000); fase = giro
            repeat(2) { g -> if (g == 1) fase = secondo; for (p in PORTE) { qui = "${g + 1}:${p.nome}"; vai(p); delay(1500); qui = "${g + 1}:Home"; vai(null); delay(700) } }
            val out = JSONObject().put("apertura_3s", riassunto(apertura)).put("navigazione", riassunto(giro)).put("secondo_giro", riassunto(secondo)).put("blocchi", dove)
            uscita!!.writeText(out.toString(2)); println(out.toString())
            kotlin.system.exitProcess(0)
        }
    }
}
