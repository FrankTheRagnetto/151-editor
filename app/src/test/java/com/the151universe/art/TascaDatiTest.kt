package com.the151universe.art

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TascaDatiTest {
    private val testo = """{"aggiornato":5,"voci":[
        {"id":"a","rel":"Art/A/eroe.aseprite","programma":"Aseprite","nome":"eroe","cartella":"Art/A","completato":false,"quando":2,"copia":"a.gif","anteprima":"a.png"},
        {"id":"b","rel":"Art/A/vecchio.aseprite","programma":"Aseprite","nome":"vecchio","cartella":"Art/A","completato":true,"quando":9,"copia":null,"anteprima":null},
        {"id":"c","rel":"Art/B/cubo.blend","programma":"Blender","nome":"cubo","cartella":"Art/B","completato":false,"quando":3,"copia":"c.glb","anteprima":null},
        {"id":"d","rel":"Libri/Quaderno.indd","programma":"DesignCraft","nome":"Quaderno","cartella":"Libri","completato":false,"quando":1,"copia":"d.pdf","anteprima":null}]}"""

    @Test fun indiceLibreriaEVisori() {
        val i = TascaDati.leggi(testo)
        assertEquals(5L, i.aggiornato)
        assertEquals(listOf("eroe"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.DAFARE).map { it.nome })
        assertEquals(listOf("vecchio"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.COMPLETATI).map { it.nome })
        assertEquals(listOf("vecchio", "eroe"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.TUTTI).map { it.nome })
        assertNull("copia null nel JSON = nessuna copia", i.voci[1].copia)
        assertEquals("immagine", TascaDati.visore(i.voci[0])); assertNull(TascaDati.visore(i.voci[1]))
        assertEquals("3d", TascaDati.visore(i.voci[2])); assertEquals("pdf", TascaDati.visore(i.voci[3]))
    }

    /** sei porte come sul PC, Godot l'ultima e solo da guardare. */
    @Test fun portaGodot() {
        assertEquals(listOf("FilmCraft", "PhotoCraft", "DesignCraft", "Aseprite", "Blender", "Godot"), TascaDati.PORTE.map { it.programma })
        assertTrue(TascaDati.soloGuarda("Godot")); assertFalse(TascaDati.soloGuarda("Blender"))
    }

    @Test fun richiesteENomi() {
        val r = JSONObject(TascaDati.json(TascaDati.Attesa("rinomina", "Art/A/eroe.aseprite", "  Eroe  ")))
        assertEquals("rinomina", r.getString("tipo")); assertEquals("Eroe", r.getString("nuovo"))
        assertFalse(JSONObject(TascaDati.json(TascaDati.Attesa("completato", "x", si = false))).getBoolean("si"))
        JSONObject(TascaDati.json(TascaDati.Attesa("cestina", "x"))).let { assertEquals("cestina", it.getString("tipo")); assertEquals("x", it.getString("rel")); assertEquals(2, it.length()) }
        assertTrue(TascaDati.nomeBuono("Gita al mare")); assertFalse(TascaDati.nomeBuono("../x")); assertFalse(TascaDati.nomeBuono(".nascosto")); assertFalse(TascaDati.nomeBuono("  "))
        assertTrue("in ordine di tempo", TascaDati.nomeAzione(999, "z") < TascaDati.nomeAzione(1000, "a"))
        assertEquals("a_b.mp4", TascaDati.nomeFile("a/b.mp4")); assertEquals("clip.mp4", TascaDati.nomeFile("..clip.mp4"))
    }

    /** «Move to Trash» toglie la scheda subito, e non torna finché il PC non l'ha tolta davvero dall'indice. */
    @Test fun attesePrimaDelPc() {
        val i = TascaDati.leggi(testo)
        val via = TascaDati.Attesa("cestina", "Art/A/eroe.aseprite")
        val nome = TascaDati.Attesa("rinomina", "Art/B/cubo.blend", "Dado")
        val fatto = TascaDati.Attesa("completato", "Libri/Quaderno.indd", si = true)
        val v = TascaDati.conAttese(i, listOf(via, nome, fatto))
        assertEquals(listOf("vecchio", "Dado", "Quaderno"), v.voci.map { it.nome })
        assertTrue(v.voci.last().completato)
        assertTrue("senza attese l'indice è lo stesso", TascaDati.conAttese(i, emptyList()) === i)
        // indice vecchio del PC (non ha ancora fatto niente): le attese restano
        assertFalse(TascaDati.fatta(via, i)); assertFalse(TascaDati.fatta(nome, i)); assertFalse(TascaDati.fatta(fatto, i))
        // indice nuovo: il file è sparito / il segno c'è → fatte
        val dopo = TascaDati.leggi(testo.replace("Art/A/eroe.aseprite", "Art/A/altro.aseprite").replace("Art/B/cubo.blend", "Art/B/Dado.blend")
            .replace("\"completato\":false,\"quando\":1", "\"completato\":true,\"quando\":1"))
        assertTrue(TascaDati.fatta(via, dopo)); assertTrue(TascaDati.fatta(nome, dopo)); assertTrue(TascaDati.fatta(fatto, dopo))
    }

    @Test fun anteprimeNette() {
        // uno sprite di 37×24 in una scheda di 478×309 px: ×12, pixel tutti uguali, mai sfocato
        assertEquals(444 to 288, TascaDati.misuraAnteprima(37, 24, 478, 309, "Aseprite"))
        // più grande della scheda: resta com'è, la scheda la rimpicciolisce
        assertEquals(700 to 700, TascaDati.misuraAnteprima(700, 700, 478, 309, "Aseprite"))
        // non pixel art: mai toccata (niente ingrandimento sfocato)
        assertEquals(128 to 128, TascaDati.misuraAnteprima(128, 128, 478, 309, "Blender"))
    }
}
