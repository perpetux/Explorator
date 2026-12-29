package com.perpetux.explorator.nucleo

import java.io.InputStream
import java.io.OutputStream

/** Un file o una cartella dentro una fonte. [dimensione] è -1 se la fonte non la conosce. */
data class Voce(
    val percorso: String,
    val nome: String,
    val cartella: Boolean,
    val dimensione: Long,
    val data: Long,
) {
    val estensione: String get() = if (cartella) "" else nome.substringAfterLast('.', "").lowercase()
}

/** File in scrittura: esiste con il suo nome solo dopo [conferma]; [annulla] non lascia tracce. */
interface Scrittura {
    val flusso: OutputStream
    fun conferma(data: Long): String
    fun annulla()
}

/**
 * Tutto ciò che si può sfogliare: memoria del telefono, canale Telegram, server FTP, archivio.
 * Pannelli e coda conoscono solo questa interfaccia. Le funzioni lanciano IOException.
 */
interface Fonte {
    /** Vero se si può solo guardare e copiare via. */
    val solaLettura: Boolean get() = false
    /** Vero se leggere un file occupa per un po' lo stesso spazio anche sul telefono. */
    val occupa: Boolean get() = false
    fun elenca(cartella: String): List<Voce>
    /** Come [elenca]; una fonte lenta passa a [mostra] ciò che ha trovato fino a quel momento. */
    fun segui(cartella: String, mostra: (List<Voce>) -> Unit): List<Voce> = elenca(cartella)
    fun voce(percorso: String): Voce?
    /** Vero se i due percorsi portano allo stesso file, anche se scritti in modo diverso ("foto" e "Foto"). */
    fun stesso(a: String, b: String): Boolean = a == b
    fun figlio(cartella: String, nome: String): String
    /**
     * Prima di leggere un file: una fonte che deve scaricarlo lo fa qui, dicendo ad [avanza] i byte arrivati.
     * Restituisce la voce com'è davvero: nome e dimensione possono cambiare.
     */
    suspend fun prepara(v: Voce, respiro: suspend () -> Unit, avanza: (Long) -> Unit): Voce = v
    fun leggi(percorso: String): InputStream
    /** Il file preparato e letto è arrivato a destinazione, oppure no: ciò che si teneva da parte non serve più. */
    fun consegnato(percorso: String, riuscito: Boolean) {}
    /** Con [occupa]: byte di questo file che sono già sul telefono. */
    fun presi(percorso: String): Long = 0
    fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura
    fun creaCartella(cartella: String, nome: String): String
    fun rinomina(percorso: String, nome: String): String
    /** Elimina un file o una cartella vuota. */
    fun elimina(percorso: String)
    /** Spostamento immediato, senza ricopiare i dati. False se la fonte non può farlo: si copia. */
    fun spostaDiretto(percorso: String, cartella: String, nome: String): Boolean = false
    /** Mette nel cestino e restituisce ciò che serve a ripristinare; nullo se la fonte non ha un cestino. */
    fun cestina(percorso: String): String? = null
    /** Byte liberi dove sta [cartella], nullo se non si sa. */
    fun spazio(cartella: String): Long? = null
}
