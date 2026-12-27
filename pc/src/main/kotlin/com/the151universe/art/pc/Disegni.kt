package com.the151universe.art.pc

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * I disegni su carta (#r2zh, #up20). Una scheda = una foto in `<cartella>/Photos/`, dove la cartella è un caricamento in
 * Material/Uploads/<nome> (#up20, 20/12: «on photocraft in the list I should see my uploaded drawing») o uno dei primi
 * in Art/Drawings/<nome>. Sta nella stanza di PhotoCraft e si apre lì, sulla sua copia fedele. Le copie le fa [disegna].
 * (La porta «Drawings» del #dnh8 è andata via con #up20: «it also messed up the design craft button».)
 */

/** Le porte della Casa: i sei programmi. */
val PORTE = PROGRAMMI

const val CARTELLA_DISEGNI = "Art/Drawings"

/** Il materiale caricato dal telefono (#up20): Material/Uploads/<nome>, una cartella per caricamento. */
const val CARICAMENTI = "Uploads"
fun caricamenti(materiale: File?): File? = materiale?.let { File(it, CARICAMENTI) }

/** Le cartelle che possono contenere disegni: Art/Drawings (i primi) e i caricamenti in Material. */
fun cartelleDisegni(radice: File, materiale: File?): List<File> = listOfNotNull(File(radice, CARTELLA_DISEGNI), caricamenti(materiale))

/** La copia da colorare di un disegno: quella che la scheda mostra e PhotoCraft apre. */
const val USCITA_PULITA = "bw"
/** Le copie che disegno.py fa di ogni foto: «<foto> - bw|grey|sticker.png». */
private val USCITE_DISEGNO = listOf(USCITA_PULITA, "grey", "sticker")

private val FOTO_DISEGNO = setOf("jpg", "jpeg", "png", "webp", "tif", "tiff", "bmp")
/** Immagini che un telefono può mandare e disegno.py non apre: si dice, invece di tacere. */
private val FOTO_ILLEGGIBILI = setOf("heic", "heif", "avif", "gif", "dng")

private fun visibile(f: File, estensioni: Set<String>) = f.isFile && !f.name.startsWith(".") && f.extension.lowercase() in estensioni
fun eFotoDisegno(f: File) = visibile(f, FOTO_DISEGNO)

/** La cartella del disegno (Material/Uploads/<nome>, o Art/Drawings/<nome>) di una foto in Photos/. */
fun cartellaDisegno(foto: File): File = foto.absoluteFile.parentFile.parentFile

private fun copiaDi(foto: File, uscita: String) = File(cartellaDisegno(foto), "${foto.nameWithoutExtension} - $uscita.png")
fun nonConvertita(foto: File) = File(cartellaDisegno(foto), "${foto.nameWithoutExtension} - not converted.txt")

/** La copia pulita accanto, se il PC l'ha già fatta. */
fun pulitoDi(foto: File): File? = copiaDi(foto, USCITA_PULITA).takeIf { it.isFile }

/** Cosa si mostra e si apre: la copia pulita, o la foto finché il PC non l'ha fatta. Niente disco per le altre voci. */
fun sorgente(v: Voce): String = if (v.disegno) pulitoDi(File(v.percorso))?.path ?: v.percorso else v.percorso

/** [f] è la foto di un disegno: in `<una delle cartelleDisegni>/<nome>/Photos/`. */
fun eDisegno(f: File, radice: File, materiale: File?): Boolean {
    val p = f.absoluteFile.parentFile ?: return false
    return p.name == "Photos" && f.extension.lowercase() in FOTO_DISEGNO + FOTO_ILLEGGIBILI && p.parentFile?.parentFile?.let { b -> cartelleDisegni(radice, materiale).any { it.absoluteFile == b } } == true
}

private fun ognuno(radice: File, materiale: File?) = cartelleDisegni(radice, materiale).flatMap(::figliDi).filter { it.isDirectory && !it.name.startsWith(".") }
private fun fotoDi(d: File) = figliDi(File(d, "Photos"))

/** I disegni: una voce per foto. Data = la più recente fra foto e copia pulita: copia rifatta = id nuovo,
 *  e il telefono riceve la nuova. Legge la Box: mai mentre si disegna lo schermo (#fs18). Una cartella che non si legge lancia. */
fun disegni(radice: File, materiale: File? = null): List<Voce> =
    ognuno(radice, materiale).flatMap { d ->
        fotoDi(d).filter(::eFotoDisegno).map { f ->
            val p = pulitoDi(f)
            Voce(f.absolutePath, maxOf(f.lastModified(), p?.lastModified() ?: 0L), f.length() + (p?.length() ?: 0L), disegno = true)
        }
    }

/** Le foto in Photos/ senza la loro copia b/n diventano disegni digitali (#r2zh): quelle del telefono e quelle messe a mano (lo
 *  scanner). Solo ciò che sta in Photos si converte: un PNG colorato dall'utente nella cartella del disegno non si tocca mai. Una foto
 *  che non si converte lascia «<foto> - not converted.txt» col motivo e non si riprova ogni 5 minuti; si riprova togliendo quel
 *  file. Una cartella che adesso non si legge aspetta il giro dopo, senza fermare le altre. */
fun disegna(radice: File, materiale: File?, convertitore: (List<File>, File) -> String = ::disegnoPython): List<String> =
    ognuno(radice, materiale).flatMap { d ->
        try { disegna(d, convertitore).map { dove(it, radice) + "/" + it.nameWithoutExtension } }
        catch (e: Exception) { println("disegno «${d.name}»: resta per il prossimo giro: ${e.message}"); emptyList() }
    }

/** Le foto di [d] diventate disegni adesso. */
private fun disegna(d: File, convertitore: (List<File>, File) -> String): List<File> {
    fun lasciaNota(f: File, perche: String) = nonConvertita(f).writeText("This photo was not turned into a drawing.\n\n$perche\n\nDelete this file to try again.\n")
    // «non risponde» non è «non c'è»: rifare una copia che c'è cancellerebbe i colori che l'utente ci ha messo sopra
    fun daFare(f: File) = !esiste(copiaDi(f, USCITA_PULITA)) && !esiste(nonConvertita(f))
    val tutte = fotoDi(d).sortedBy { it.name }
    val foto = tutte.filter { eFotoDisegno(it) && daFare(it) }
    val errore = if (foto.isEmpty()) "" else convertitore(foto, d)
    val (fatte, mancate) = foto.partition { f -> USCITE_DISEGNO.all { copiaDi(f, it).isFile } }
    for (f in mancate) if (siLegge(f)) lasciaNota(f, errore.ifBlank { "unknown reason" })
    // la stessa foto accanto in un formato buono (stesso nome) basta: il suo «not converted» la fermerebbe
    for (f in tutte) if (visibile(f, FOTO_ILLEGGIBILI) && daFare(f) && tutte.none { eFotoDisegno(it) && it.nameWithoutExtension == f.nameWithoutExtension })
        lasciaNota(f, "The PC cannot read .${f.extension.lowercase()} photos: save it as JPEG and upload it again.")
    return fatte.map { File(d, it.name) }
}

/** disegno.py (risorsa) sulle [foto], copie in [dove]; torna ciò che ha detto sull'errore (vuoto = niente). Una per volta: una
 *  foto troppo grande per il tetto di RAM ferma solo sé stessa. */
fun disegnoPython(foto: List<File>, dove: File): String = foto.map { f ->
    Pesante.conErrori(listOf("python3", Anteprime.risorsa("disegno.py").path, f.path, "--uscita", dove.path), 30, TimeUnit.MINUTES, Pesante.TETTO_DISEGNO)
}.filter { it.isNotEmpty() }.joinToString("\n")

/** La foto e tutto ciò che il PC ne ha fatto: si spostano insieme. Solo i suoi nomi esatti: «<foto> - colori.png» è dell'utente.
 *  La foto per ultima: è lei a dire al giro dopo che il lavoro non era finito. */
fun fileDelDisegno(foto: File): List<File> =
    (USCITE_DISEGNO.map { copiaDi(foto, it) } + nonConvertita(foto)).filter(::esiste) + foto

/** Nel cestino: la cartella intera (un posto solo da ripristinare) se dentro c'è solo questo disegno; con un'altra foto o un lavoro
 *  dell'utente accanto (un .pcraft, un PNG colorato), la foto e le sue copie. */
fun cestinaDisegno(foto: File, radice: File): String? {
    val d = cartellaDisegno(foto); val suoi = fileDelDisegno(foto)
    val altro = (figliDi(d).filter { it.name != "Photos" } + fotoDi(d)).any { !it.name.startsWith(".") && it.absoluteFile !in suoi.map(File::getAbsoluteFile) }
    return if (altro) suoi.firstNotNullOfOrNull { cestina(it, radice) } else cestina(d, radice)
}

/** Rinomina la foto e le sue copie (stesso nome davanti); se è l'unica, anche la cartella del disegno. Tutto o niente: se una mossa
 *  fallisce le altre tornano indietro. [sposta] riceve la foto, dove finirà, e le mosse da fare. Torna dov'è adesso la foto (lo stesso
 *  nome = niente da fare); lancia [Rifiutata] se il nome non va. */
fun rinominaDisegno(foto: File, nuovo: String, sposta: (File, File, () -> Unit) -> Unit = { _, _, muovi -> muovi() }): File {
    val n = nuovo.trim(); val base = foto.nameWithoutExtension
    val mosse = fileDelDisegno(foto).map { f -> f to File(f.parentFile, n + f.name.removePrefix(base)) }.toMutableList()
    if (!nomeBuono(n) || mosse.any { !nomeBuono(it.second.name) }) throw Rifiutata(ESITO_NOME, "rifiutata: nome «$n»")
    if (n == base) return foto
    mosse.firstOrNull { (_, a) -> a.exists() }?.let { throw Rifiutata(ESITO_C_E_GIA, "rifiutata: «${it.second.name}» c'è già") }
    var arrivo = mosse.last().second
    val d = cartellaDisegno(foto); val dd = File(d.parentFile, n)
    if (fotoDi(d).count(::eFotoDisegno) == 1) {   // è tutto il disegno: la cartella prende il nome con lui
        // un altro disegno si chiama già così: due schede uguali, e questa cartella resterebbe col nome vecchio (#n8h6)
        if (dd.exists()) throw Rifiutata(ESITO_C_E_GIA, "rifiutata: «${dd.name}» c'è già")
        mosse += d to dd; arrivo = File(dd, "Photos/${arrivo.name}")
    }
    sposta(foto, arrivo) {
        val fatte = ArrayList<Pair<File, File>>()
        try { for (m in mosse) { Files.move(m.first.toPath(), m.second.toPath()); fatte += m } }
        catch (e: Exception) { for ((da, a) in fatte.asReversed()) runCatching { Files.move(a.toPath(), da.toPath()) }; throw e }
    }
    return arrivo
}
