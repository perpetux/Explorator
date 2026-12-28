package com.perpetux.explorator

import com.perpetux.explorator.link.Brano
import com.perpetux.explorator.link.con
import com.perpetux.explorator.link.etichette
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EtichetteTest {
    /** Rilegge i pezzi di un'intestazione ID3v2.3. */
    private fun leggi(b: ByteArray): Map<String, ByteArray> {
        assertEquals("ID3", String(b, 0, 3)); assertEquals(3, b[3].toInt())
        val lungo = (6..9).fold(0) { a, i -> (a shl 7) or b[i].toInt() }
        assertEquals(b.size - 10, lungo)
        val r = LinkedHashMap<String, ByteArray>()
        var p = 10
        while (p < b.size) {
            val n = (4..7).fold(0) { a, i -> (a shl 8) or (b[p + i].toInt() and 0xFF) }
            r[String(b, p, 4)] = b.copyOfRange(p + 10, p + 10 + n)
            p += 10 + n
        }
        return r
    }
    private fun ByteArray.testo() = String(copyOfRange(3, size), Charsets.UTF_16LE)

    @Test fun complete() {
        val foto = ByteArray(300) { it.toByte() }
        val p = leggi(etichette(Brano("Perché 東京", "A", "Raccolta", 12), foto))
        assertEquals(listOf("TIT2", "TPE1", "TALB", "TRCK", "APIC"), p.keys.toList())
        assertEquals("Perché 東京", p["TIT2"]!!.testo()); assertEquals("12", p["TRCK"]!!.testo())
        assertArrayEquals(foto, p["APIC"]!!.copyOfRange(p["APIC"]!!.size - 300, p["APIC"]!!.size))
    }
    @Test fun soloTitolo() { assertEquals(setOf("TIT2"), leggi(etichette(Brano("x", " "), null)).keys) }
    @Test fun ilSitoVinceSoloSeSa() {
        val d = JSONObject().put("titolo", "Vero").put("artista", JSONObject.NULL).put("copertina", "file:///x")
        assertEquals(Brano("Vero", "A", "Album", 3, "https://e.com/1.jpg"), Brano("x", "A", "Album", 3, "https://e.com/1.jpg").con(d))
    }
}
