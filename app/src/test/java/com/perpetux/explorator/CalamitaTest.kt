package com.perpetux.explorator

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalamitaTest {
    private val linguetta = Rect(500f, 2000f, 900f, 2100f)
    /** [d] punti sopra la linguetta, su uno schermo di densità 2. */
    private fun a(d: Int, presa: Boolean = false, cartella: Boolean = false) = calamita(Offset(700f, 2000f - d * 2), linguetta, presa, cartella, 2f)

    @Test fun lontanaNonTira() = assertEquals(Tiro(), a(120))
    @Test fun avvicinandosiTiraDiPiu() {
        assertTrue(a(80).forza > 0 && a(60).forza > a(80).forza)
        assertFalse(a(60).presa)
        assertEquals(Tiro(1f, true), a(35))
    }
    @Test fun perStaccarsiServePiuStrada() {
        assertFalse(a(50).presa)
        assertTrue(a(50, presa = true).presa)
        assertFalse(a(65, presa = true).presa)
    }
    @Test fun laCartellaSottoIlDitoVince() {
        assertEquals(Tiro(), a(20, cartella = true))
        assertEquals(Tiro(), a(20, presa = true, cartella = true))
        assertTrue(calamita(linguetta.center, linguetta, false, true, 2f).presa)
    }
    @Test fun tiraAncheDiLato() = assertTrue(calamita(Offset(440f, 2050f), linguetta, false, false, 2f).presa)

    @Test fun versoDelMovimento() {
        assertEquals(1, verso(null, "/m/0"))
        assertEquals(1, verso("/m/0", "/m/0/a"))
        assertEquals(-1, verso("/m/0/a", "/m/0"))
        assertEquals(-1, verso("/m/0", null))
        assertEquals(1, verso("/m/0/ab", "/m/0/a"))
        assertEquals(0, verso("/m/0", "/m/0"))
    }

    @Test fun indietro() {
        assertEquals(null, sopra("/m/0/Download", "/m/0/Download", "/m/0"))
        assertEquals("/m/0/Download", sopra("/m/0/Download/a", "/m/0/Download", "/m/0"))
        assertEquals("/m/0", sopra("/m/0/Download", "/m/0", "/m/0"))
        assertEquals("/m/0", sopra("/m/0/Download", null, "/m/0"))
        assertEquals(null, sopra("/m/0", null, "/m/0"))
    }
}
