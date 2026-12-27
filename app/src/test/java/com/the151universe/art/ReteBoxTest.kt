package com.the151universe.art

import com.jcraft.jsch.JSchException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** La porta di riserva (#n8h6): dove un operatore mobile blocca la 23 si guardava (BoxFile → 22) ma non si caricava. */
class ReteBoxTest {
    private fun consegna(porta: Int) = ReteBox.valida(mapOf("app" to "editor", "host" to "box.esempio", "port" to porta, "user" to "u",
        "key" to "PRIVATE KEY finta", "known" to "x", "dev" to "prova", "dir" to "prova")).also { ReteBox.consegnata(it.host) }

    @After fun chiudi() = ReteBox.consegnata(null)

    @Test fun laRiserva() {
        assertEquals(22, ReteBox.riserva(consegna(23))); assertEquals(0, ReteBox.riserva(consegna(22)))
        val c = consegna(23); ReteBox.consegnata(null); assertEquals("host non consegnato: nessuna porta", 0, ReteBox.riserva(c))
    }

    @Test fun ilCaricamentoProvaLaRiserva() {
        val provate = ArrayList<Int>()
        val solo22: (Int) -> String = { provate += it; if (it == 23) throw JSchException("bloccata") else "ok" }
        assertEquals("ok" to 22, TascaCarica.conRiserva(23, 22, 0, solo22)); assertEquals(listOf(23, 22), provate)
        provate.clear(); assertEquals("quella buona si ricorda", "ok" to 22, TascaCarica.conRiserva(23, 22, 22, solo22)); assertEquals(listOf(22), provate)
        assertThrows(JSchException::class.java) { TascaCarica.conRiserva(23, 0, 0, solo22) }
    }
}
