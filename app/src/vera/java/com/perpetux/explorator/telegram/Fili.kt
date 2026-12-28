package com.perpetux.explorator.telegram

import org.drinkless.tdlib.JsonClient

/** Chiave dell'app, scritta durante la build in una piccola libreria a parte. */
private object Chiave {
    init { System.loadLibrary("chiave") }
    @JvmStatic external fun k(q: Int): String
}

/** Nullo nelle build senza chiave o senza TDLib: lì Telegram non compare. */
fun filoTelegram(): Filo? = try {
    val numero = Chiave.k(0).toInt()
    object : Filo {
        override val id = numero
        override val chiave get() = Chiave.k(1)
        override fun nuovo(): Int {
            JsonClient.execute("""{"@type":"setLogVerbosityLevel","new_verbosity_level":1}""")
            return JsonClient.createClientId()
        }
        override fun manda(client: Int, richiesta: String) = JsonClient.send(client, richiesta)
        override fun ricevi(secondi: Double): String? = JsonClient.receive(secondi)
    }
} catch (_: Throwable) { null }
