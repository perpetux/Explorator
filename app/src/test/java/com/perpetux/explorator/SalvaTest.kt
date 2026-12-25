package com.perpetux.explorator

import com.perpetux.explorator.nucleo.traScelti
import com.perpetux.explorator.salva.Intero
import com.perpetux.explorator.salva.fileLink
import com.perpetux.explorator.salva.leggiLink
import com.perpetux.explorator.salva.nomeSicuro
import com.perpetux.explorator.salva.nomiUnici
import com.perpetux.explorator.salva.soloLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException

/** Nomi e contenuti che arrivano da altre app; selezione a intervallo. */
class SalvaTest {
    private fun n(s: String?) = nomeSicuro(s, "File")

    @Test fun nomiOstili() {
        assertEquals("x.txt", n("../../x.txt"))
        assertEquals("b", n("a/b"))
        assertEquals("b", n("a\\b"))
        for (s in listOf(null, "", " ", ".", "..", "...", "a/", "‮", "x.explorator-parziale")) assertEquals("File", n(s))
        assertEquals("nascosto", n(".nascosto"))
        assertEquals("fotogpj.exe", n("foto‮gpj.exe"))
        assertEquals("a_b_.txt", n("a:b?.txt"))
        assertEquals("fine", n("fine. ."))
        assertEquals("ab", n("a\u0000\nb"))
    }

    @Test fun nomiNormaliIntatti() {
        for (s in listOf("Caffè 🎄.jpg", "a.tar.gz", "IMG-20261225-WA0001.jpg", "senza estensione")) assertEquals(s, n(s))
    }

    @Test fun nomeLungo() {
        val r = n("🎄".repeat(100) + ".jpg")
        assertTrue(r.toByteArray().size <= 240)
        assertTrue(r.endsWith("🎄.jpg"))
        assertTrue(n("a".repeat(400)).length <= 240)
    }

    @Test fun omonimiInsieme() {
        val r = nomiUnici(listOf("image.jpg", "Image.jpg", "image (1).jpg", "image.jpg"))
        assertEquals(4, r.map { it.lowercase() }.toSet().size)
        assertEquals("image.jpg", r[0])
        assertEquals("image (1).jpg", r[2])
    }

    @Test fun link() {
        assertEquals("https://example.com/a?b=1", soloLink(" https://example.com/a?b=1\n"))
        for (s in listOf("guarda https://example.com", "javascript:alert(1)", "intent://x", "file:///data", "https://")) assertNull(s, soloLink(s))
        assertEquals("https://example.com/", leggiLink(fileLink("https://example.com/")))
        assertNull(leggiLink("[InternetShortcut]\nURL=file:///data/x"))
        assertNull(leggiLink("altro"))
    }

    @Test fun copiaTroncata() {
        assertThrows(EOFException::class.java) { Intero(ByteArray(10).inputStream(), 20).readBytes() }
        assertEquals(10, Intero(ByteArray(10).inputStream(), 10).readBytes().size)
        assertEquals(10, Intero(ByteArray(10).inputStream(), -1).readBytes().size)
    }

    @Test fun intervallo() {
        val v = listOf("a", "b", "c", "d", "e")
        assertEquals(setOf("b", "c", "d"), traScelti(v, setOf("d", "b")))
        assertEquals(setOf("c"), traScelti(v, setOf("c")))
        assertEquals(emptySet<String>(), traScelti(v, emptySet()))
    }
}
