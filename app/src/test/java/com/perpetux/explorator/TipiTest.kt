package com.perpetux.explorator

import com.perpetux.explorator.scegli.adatto
import com.perpetux.explorator.scegli.tipiChiesti
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tipi di file chiesti dalle altre app. */
class TipiTest {
    private val noti = setOf("application/pdf", "image/png", "text/plain")
    private fun t(tipo: String?, vararg elenco: String) = tipiChiesti(tipo, elenco.toList()) { it in noti }

    @Test fun chiesti() {
        assertEquals(listOf("image/*"), t("image/*"))
        // L'elenco, se c'è, conta più del tipo.
        assertEquals(listOf("application/pdf", "image/*"), t("*/*", "application/pdf", "Image/*"))
        assertEquals(listOf("text/plain"), t("text/plain; charset=utf-8"))
    }

    @Test fun nelDubbioTutti() {
        val tutti = listOf("*/*")
        assertEquals(tutti, t(null))
        assertEquals(tutti, t("*/*"))
        assertEquals(tutti, t("application/x-mai-visto"))
        assertEquals(tutti, t("*/*", "image/png", ".pdf"))
    }

    @Test fun adatti() {
        assertTrue(adatto(listOf("image/*"), "image/png"))
        assertFalse(adatto(listOf("image/*"), "video/mp4"))
        assertFalse(adatto(listOf("application/pdf"), "text/plain"))
        assertTrue(adatto(listOf("*/*"), "text/plain"))
        assertTrue(adatto(listOf("image/*"), null))
    }
}
