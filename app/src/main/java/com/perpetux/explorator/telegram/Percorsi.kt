package com.perpetux.explorator.telegram

import java.io.File

/*
 * Percorsi di Telegram, fatti come quelli del telefono:
 * tg:/CHAT, tg:/CHAT/tARGOMENTO e, dentro, MESSAGGIO~nome.pdf. Il nome serve a leggere l'elenco, il file lo trova il messaggio.
 */
const val RADICE = "tg:/"

fun diTelegram(percorso: String) = percorso.startsWith(RADICE)

fun percorsoChat(chat: Long) = "$RADICE$chat"
fun percorsoArgomento(chat: Long, argomento: Int) = "$RADICE$chat/t$argomento"

fun chatDi(percorso: String): Long = percorso.removePrefix(RADICE).substringBefore('/').toLong()
fun argomentoDi(cartella: String): Int = cartella.removePrefix(RADICE).substringAfter('/', "").removePrefix("t").toIntOrNull() ?: 0
fun messaggioDi(percorso: String): Long? = percorso.substringAfterLast('/').substringBefore('~', "").toLongOrNull()

/** Nome da mostrare di un file, senza il numero del messaggio. */
fun nomeDi(percorso: String): String = File(percorso).name.let { if (diTelegram(percorso)) it.substringAfter('~') else it }
