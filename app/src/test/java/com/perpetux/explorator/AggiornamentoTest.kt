package com.perpetux.explorator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AggiornamentoTest {
    private fun build(n: Int) = Nuova("0.3.1", n, "", 1)

    @Test fun vinceLaBuildPiuNuova() {
        assertEquals(66, Aggiornamento.piuNuova(build(60), build(66))?.build)
        assertEquals(67, Aggiornamento.piuNuova(build(67), build(66))?.build)
        assertEquals(66, Aggiornamento.piuNuova(null, build(66))?.build)
        assertNull(Aggiornamento.piuNuova(null, null))
    }
}
