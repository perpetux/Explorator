package com.perpetux.explorator.nucleo

import kotlinx.coroutines.delay
import java.io.File

/**
 * Dove andare quando [cartella] non si legge più: lei stessa se torna, altrimenti la prima cartella superiore che c'è,
 * nulla se manca tutto il volume [radice].
 *
 * Quando si toglie una scheda Android smonta anche la memoria interna, a volte per più di dieci secondi, e nel frattempo
 * può farla vedere e sparire di nuovo: la cartella si dà per persa solo se la radice resta leggibile per un po'.
 * La memoria interna ([torna]) torna sempre e si aspetta; una scheda può non tornare.
 */
suspend fun attendiCartella(cartella: String, radice: String, torna: Boolean, leggibile: suspend (String) -> Boolean, cartellaVera: suspend (String) -> Boolean): String? {
    var assenze = 0
    var presenze = 0
    while (true) {
        if (cartellaVera(cartella)) return cartella
        if (!leggibile(radice)) {
            presenze = 0
            if (!torna && ++assenze > 8) return null
        } else if (++presenze > 3) {
            var c = File(cartella).parent
            while (c != null && (c == radice || c.startsWith("$radice/"))) {
                if (cartellaVera(c)) return c
                c = File(c).parent
            }
            presenze = 0
            if (!torna && ++assenze > 8) return null
        }
        delay(300)
    }
}
