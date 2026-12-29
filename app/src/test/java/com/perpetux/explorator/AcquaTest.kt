package com.perpetux.explorator

import org.junit.Assert.assertTrue
import org.junit.Test

class AcquaTest {
    private val acqua = Acqua()
    private fun tutte() = (0 until Acqua.PUNTI).map { acqua.altezza(acqua.davanti, it) }
    private fun muovi(secondi: Float, mano: Mano, forza: Float = 0f, presa: Boolean = false, x: (Float) -> Float = { 200f }) {
        var t = 0f
        while (t < secondi) {
            acqua.passo(1 / 60f, 400f, mano, x(t), 200f, 100f, forza, presa)
            // Sotto il nome, che finisce a circa 40 dp dal fondo.
            assertTrue("troppo alta ${tutte().max()}", tutte().all { it.isFinite() && it < 44 })
            t += 1 / 60f
        }
    }

    @Test fun `si vede appena si prendono i file`() {
        muovi(.5f, Mano.TRASCINA)
        assertTrue("${tutte().min()}", tutte().min() > 6)
    }

    @Test fun `non scopre mai il fondo nemmeno a scatti`() {
        muovi(.5f, Mano.TRASCINA)
        var minima = 99f
        repeat(8) { giro ->
            muovi(.2f, Mano.TRASCINA) { t -> if (giro % 2 == 0) 40 + t * 1600 else 360 - t * 1600 }
            minima = minOf(minima, tutte().min())
        }
        assertTrue("$minima", minima > 5)
    }

    @Test fun `si raccoglie sotto la cartella e poi se ne va`() {
        muovi(2.5f, Mano.TRASCINA, 1f, true) { 110f }
        val h = tutte()
        assertTrue(h[15] > h[55] + 10)
        acqua.tuffo(100f, 400f)
        muovi(1f, Mano.LASCIATI)
        assertTrue(!acqua.ferma)
        muovi(6f, Mano.VIA)
        assertTrue(acqua.ferma)
    }
}
