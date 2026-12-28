package com.perpetux.explorator.link

import com.perpetux.explorator.salva.nomeSicuro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicLong

/** Ciò che un indirizzo dice di sé; [byte] è -1 se non lo dice. */
data class Sonda(val indirizzo: String, val nome: String, val tipo: String, val byte: Long, val pezzi: Boolean)

/** La pagina ha risposto di no: riprovare non serve. */
class Rifiutato(val codice: Int) : IOException("HTTP $codice")

private const val AGENTE = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
private const val PARTI = 4
private const val MINIMO = 8L * 1024 * 1024
private const val TENTATIVI = 10

/** Segue i rimandi a mano: Java non passa da http a https, e i cookie non devono finire a un altro sito. */
private fun apri(indirizzo: String, intestazioni: Map<String, String>, intervallo: String?): HttpURLConnection {
    var u = URL(indirizzo)
    val primo = u.host
    repeat(8) {
        if (u.protocol != "http" && u.protocol != "https") throw Rifiutato(0)
        val c = u.openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", AGENTE)
        for ((k, v) in intestazioni) {
            if (k.equals("Range", true) || k.equals("Host", true) || k.equals("Accept-Encoding", true)) continue
            if (u.host != primo && (k.equals("Cookie", true) || k.equals("Authorization", true))) continue
            c.setRequestProperty(k, v)
        }
        // Senza compressione: le dimensioni devono essere quelle vere.
        c.setRequestProperty("Accept-Encoding", "identity")
        if (intervallo != null) c.setRequestProperty("Range", intervallo)
        val r = c.responseCode
        if (r in listOf(301, 302, 303, 307, 308)) {
            val dove = c.getHeaderField("Location")
            c.disconnect()
            u = URL(u, dove ?: throw Rifiutato(r))
        } else if (r == 200 || r == 206) return c
        else {
            c.disconnect()
            if (r == 408 || r == 429 || r >= 500) throw IOException("HTTP $r")
            throw Rifiutato(r)
        }
    }
    throw Rifiutato(310)
}

private fun totale(c: HttpURLConnection): Long =
    if (c.responseCode == 206) c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1 else c.contentLengthLong

fun nomeDaRisposta(disposizione: String?, indirizzo: String): String {
    fun sciogli(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    val d = disposizione.orEmpty()
    val n = Regex("filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(d)?.let { sciogli(it.groupValues[1].trim()) }
        ?: Regex("filename\\s*=\\s*(?:\"([^\"]+)\"|([^;]+))", RegexOption.IGNORE_CASE).find(d)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        ?: sciogli(indirizzo.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "").substringAfterLast('/'))
    return nomeSicuro(n, "File")
}

suspend fun sonda(indirizzo: String): Sonda = withContext(Dispatchers.IO) {
    val c = apri(indirizzo, emptyMap(), "bytes=0-")
    try {
        val tipo = c.contentType.orEmpty().substringBefore(';').trim().lowercase()
        Sonda(c.url.toString(), nomeDaRisposta(c.getHeaderField("Content-Disposition"), c.url.toString()), tipo, totale(c), c.responseCode == 206)
    } finally { c.disconnect() }
}

/**
 * Scarica in [arrivo]. I file grandi in quattro parti insieme, se il server lo permette; se la rete cade si riprende da dove si era.
 * [respiro] può aspettare (pausa) o interrompere; [avanza] riceve i byte arrivati finora.
 */
suspend fun scaricaFile(indirizzo: String, intestazioni: Map<String, String>, arrivo: File, respiro: suspend () -> Unit, avanza: (Long) -> Unit) =
    withContext(Dispatchers.IO) {
        val fatti = AtomicLong()
        val prima = insisti(respiro) { apri(indirizzo, intestazioni, "bytes=0-") }
        val totale = totale(prima)
        val pezzi = prima.responseCode == 206 && totale > 0
        prima.disconnect()
        RandomAccessFile(arrivo, "rw").use { it.setLength(0) }
        suspend fun parte(da: Long, a: Long) {
            var pos = da
            var tentativi = 0
            while (a < 0 || pos <= a) {
                respiro()
                val inizio = pos
                try {
                    if (!pezzi && pos > 0) { fatti.addAndGet(-pos); pos = 0 }
                    val c = apri(indirizzo, intestazioni, if (pezzi) "bytes=$pos-$a" else null)
                    if (pezzi && (c.responseCode != 206 || totale(c) != totale)) { c.disconnect(); throw Rifiutato(c.responseCode) }
                    coroutineScope {
                        // Chiudere il collegamento è l'unico modo di svegliare una lettura ferma.
                        val guardia = launch { try { awaitCancellation() } finally { c.disconnect() } }
                        try {
                            RandomAccessFile(arrivo, "rw").use { f ->
                                f.seek(pos)
                                val b = ByteArray(64 * 1024)
                                c.inputStream.use { i ->
                                    while (a < 0 || pos <= a) {
                                        respiro()
                                        val n = i.read(b)
                                        if (n < 0) break
                                        f.write(b, 0, n)
                                        pos += n
                                        avanza(fatti.addAndGet(n.toLong()))
                                    }
                                }
                            }
                        } finally { guardia.cancel() }
                    }
                    if (a < 0) return
                    if (pos <= a) throw IOException("interrotto")
                } catch (e: CancellationException) { throw e
                } catch (e: IOException) {
                    if (e is Rifiutato || pienoODisco(e)) throw e
                    if (pos > inizio) tentativi = 0
                    if (++tentativi > TENTATIVI) throw e
                    delay(minOf(500L shl tentativi, 15_000))
                }
            }
        }
        val quante = if (pezzi && totale >= MINIMO) PARTI else 1
        val passo = totale / quante
        coroutineScope {
            (0 until quante).map { i -> async { parte(i * passo, if (i == quante - 1) (if (totale > 0) totale - 1 else -1) else (i + 1) * passo - 1) } }.awaitAll()
        }
        if (totale >= 0 && arrivo.length() != totale) throw IOException("${arrivo.length()}/$totale")
    }

private fun pienoODisco(e: IOException) = e.message.orEmpty().let { "ENOSPC" in it || "No space left" in it }

private suspend fun <T> insisti(respiro: suspend () -> Unit, azione: () -> T): T {
    var n = 0
    while (true) {
        respiro()
        try { return azione() } catch (e: IOException) {
            if (e is Rifiutato || ++n > 5) throw e
            delay(minOf(500L shl n, 15_000))
        }
    }
}
