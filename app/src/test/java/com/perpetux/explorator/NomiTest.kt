package com.perpetux.explorator

import com.perpetux.explorator.ui.accorcia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NomiTest {
    @Test fun `un nome che entra resta intero`() = assertEquals("Download", accorcia("Download") { it.length <= 8 })

    @Test fun `si toglie dal mezzo e resta la fine`() = assertEquals("line-aw…e-1.3.0", accorcia("line-awesome-1.3.0") { it.length <= 15 }.also { assertTrue(it.length <= 15) })

    @Test fun `gli spazi accanto ai puntini spariscono`() = assertEquals("Foto…orno", accorcia("Foto del giorno") { it.length <= 9 })

    @Test fun `emoji mai a meta`() {
        val nome = "\uD83D\uDCF7".repeat(10)
        for (n in 3..19) accorcia(nome) { it.length <= n }.let { x ->
            assertTrue(x.split("…").all { it.length % 2 == 0 })
        }
    }

    @Test fun `senza posto non si blocca`() { accorcia("abcdef") { false }; accorcia("a") { false }; accorcia("") { false } }
}
