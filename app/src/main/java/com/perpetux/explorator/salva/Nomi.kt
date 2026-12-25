package com.perpetux.explorator.salva

import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.nomeLibero
import java.io.EOFException
import java.io.FilterInputStream
import java.io.InputStream

/** Caratteri di controllo e quelli che invertono la scrittura, con cui "gpj.exe" si può far leggere "exe.jpg". */
private val INVISIBILI = Regex("[\\p{Cntrl}\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
private val VIETATI = Regex("[:*?\"<>|]")

/** Il nome arriva da un'altra app: non deve uscire dalla cartella, nascondersi o essere rifiutato da una scheda SD. */
fun nomeSicuro(grezzo: String?, ripiego: String): String {
    val n = grezzo.orEmpty().substringAfterLast('/').substringAfterLast('\\')
        .replace(INVISIBILI, "").replace(VIETATI, "_").trim().trimEnd('.', ' ').trimStart('.', ' ')
    if (n.isEmpty() || n.endsWith(FonteLocale.PARZIALE)) return ripiego
    if (n.toByteArray().size <= 240) return n
    val coda = n.substringAfterLast('.', "").takeIf { it.length in 1..10 }?.let { ".$it" }.orEmpty()
    var base = n.removeSuffix(coda)
    while ((base + coda).toByteArray().size > 240) base = base.substring(0, base.offsetByCodePoints(base.length, -1))
    return base + coda
}

/** Due file condivisi insieme possono chiamarsi allo stesso modo, anche solo con maiuscole diverse. */
fun nomiUnici(nomi: List<String>): List<String> {
    val usati = nomi.mapTo(HashSet()) { it.lowercase() }
    val visti = HashSet<String>()
    return nomi.map { n ->
        if (visti.add(n.lowercase())) n
        else nomeLibero(n, false) { it.lowercase() in usati }.also { usati += it.lowercase(); visti += it.lowercase() }
    }
}

/** L'indirizzo se il testo condiviso è solo un collegamento a una pagina. */
fun soloLink(testo: String): String? =
    testo.trim().takeIf { t -> t.none(Char::isWhitespace) && Regex("https?://.+", RegexOption.IGNORE_CASE).matches(t) }

fun fileLink(indirizzo: String) = "[InternetShortcut]\r\nURL=$indirizzo\r\n"

/** Indirizzo dentro un file .url; solo pagine web. */
fun leggiLink(contenuto: String): String? =
    contenuto.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("URL=", ignoreCase = true) }?.substring(4)?.let(::soloLink)

/** Se arrivano meno byte di [attesi] è un errore, non la fine del file: una copia troncata sembrerebbe buona. */
class Intero(i: InputStream, private val attesi: Long) : FilterInputStream(i) {
    private var letti = 0L
    override fun read(): Int = super.read().also { conta(if (it < 0) -1 else 1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also(::conta)
    private fun conta(n: Int) { if (n >= 0) letti += n else if (letti < attesi) throw EOFException("$letti/$attesi") }
}
