package com.perpetux.explorator.scegli

private const val TUTTI = "*/*"

/**
 * Tipi di file che l'altra app accetta. Se tra quelli chiesti ce n'è uno scritto male o che Android non conosce ([noto]),
 * non si può dire quali file lo siano: si mostrano tutti.
 */
fun tipiChiesti(tipo: String?, elenco: List<String>, noto: (String) -> Boolean): List<String> {
    val t = elenco.ifEmpty { listOfNotNull(tipo) }.map { it.substringBefore(';').trim().lowercase() }
    return if (t.isEmpty() || t.any { '/' !in it || !it.endsWith("/*") && !noto(it) }) listOf(TUTTI) else t.distinct()
}

/** [tipo] nullo: file di tipo sconosciuto, lo giudica chi lo sceglie. */
fun adatto(tipi: List<String>, tipo: String?) =
    tipo == null || tipi.any { it == TUTTI || it == tipo.lowercase() || it.endsWith("/*") && tipo.lowercase().startsWith(it.dropLast(1)) }
