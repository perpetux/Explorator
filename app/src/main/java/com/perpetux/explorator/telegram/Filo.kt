package com.perpetux.explorator.telegram

/** Collegamento con TDLib, la libreria ufficiale di Telegram: messaggi JSON che vanno e vengono. */
interface Filo {
    val id: Int
    val chiave: String
    fun nuovo(): Int
    fun manda(client: Int, richiesta: String)
    /** Prossimo messaggio, o nullo dopo [secondi]. Un solo filo di esecuzione alla volta. */
    fun ricevi(secondi: Double): String?
}
