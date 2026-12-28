package com.perpetux.explorator

import com.perpetux.explorator.nucleo.attendiCartella
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cartella aperta quando si toglie una scheda. Ogni lettera è un controllo: T tutto c'è, R solo la radice, N niente. */
class AttesaTest {
    private suspend fun prova(storia: String, torna: Boolean): String? {
        var i = -1
        fun ora() = storia[minOf(i, storia.length - 1)]
        return attendiCartella("/m/0/a/b", "/m/0", torna, { ora() != 'N' }) {
            if (it == "/m/0/a/b") i++
            when (ora()) { 'T' -> true; 'R' -> it == "/m/0"; else -> false }
        }
    }

    @Test fun laMemoriaTorna() = runTest { assertEquals("/m/0/a/b", prova("N".repeat(60) + "T", true)) }
    @Test fun leggibileUnAttimoPoiSparisce() = runTest { assertEquals("/m/0/a/b", prova("RNNNNRRNNNT", true)) }
    @Test fun cartellaEliminata() = runTest { assertEquals("/m/0", prova("R", true)) }
    @Test fun schedaTolta() = runTest { assertEquals(null, prova("N", false)) }
    @Test fun schedaCheTorna() = runTest { assertEquals("/m/0/a/b", prova("NNNT", false)) }
}
