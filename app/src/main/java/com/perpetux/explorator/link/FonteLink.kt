package com.perpetux.explorator.link

import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Scrittura
import com.perpetux.explorator.nucleo.Voce
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

/** [byte] è -1 se non si sa; il nome è quello da dare al file. Con [brano] l'audio diventa un MP3. */
data class DaScaricare(val nome: String, val byte: Long, val come: Come, val brano: Brano? = null)

/**
 * Ciò che si è scelto da una pagina, eventualmente in una cartella [dentro]. Ogni file si scarica nel [registro], poi il motore lo copia.
 * [gia]: indici dei file arrivati prima che l'app venisse chiusa.
 */
class FonteLink(
    private val elenco: List<DaScaricare>, private val dentro: String?, private val registro: Registro, private val motori: Esecutore, gia: Set<Int> = emptySet(),
) : Fonte {
    private val voci = elenco.associateBy { if (dentro == null) it.nome else "$dentro/${it.nome}" }
    private val arrivati = ConcurrentHashMap<String, File>()
    private val lunghezze = ConcurrentHashMap<String, Long>()
    private val indici = voci.keys.withIndex().associate { it.value to it.index }
    private val fatti: MutableSet<Int> = ConcurrentHashMap.newKeySet<Int>().apply { addAll(gia) }

    val radici get() = if (dentro != null) listOf(dentro) else voci.keys.toList()

    override val solaLettura get() = true
    override val occupa get() = true

    override fun elenca(cartella: String) = if (cartella == dentro) voci.keys.filter { !arrivato(it) }.map { voce(it)!! } else emptyList()

    fun arrivato(percorso: String) = indici[percorso]?.let { it in fatti } == true

    /** Da qui in poi, se l'app viene chiusa, questi [percorsi] si riprendono. */
    fun registra(percorsi: List<String>, cartella: String, conflitto: Conflitto) {
        // Senza spazio per annotarlo si scarica lo stesso.
        runCatching { registro.scrivi(Ripresa(elenco, dentro, percorsi, cartella, conflitto, fatti.toSet())) }
    }

    /** Finito o annullato: niente da riprendere. */
    fun chiudi() {
        arrivati.clear()
        registro.togli()
    }

    override fun voce(percorso: String): Voce? =
        if (percorso == dentro) Voce(percorso, percorso, true, 0, 0)
        else voci[percorso]?.let { Voce(percorso, it.nome, false, lunghezze[percorso] ?: it.byte, 0) }

    override fun figlio(cartella: String, nome: String) = if (cartella.isEmpty()) nome else "$cartella/$nome"

    override suspend fun prepara(v: Voce, respiro: suspend () -> Unit, avanza: (Long) -> Unit): Voce {
        val voce = voci[v.percorso] ?: throw FileNotFoundException(v.percorso)
        val come = voce.come
        val posto = registro.posto(indici.getValue(v.percorso)).apply { mkdirs() }
        try {
            // Era pronto quando l'app è stata chiusa: mancava solo la copia.
            pronto(posto)?.let { avanza(it.length()); return consegna(v, come, it) }
            val mp3 = voce.brano != null
            val (preso, dati) = when (come) {
                is Come.Diretto -> diretto(come, posto, respiro, avanza) to null
                is Come.Ytdlp -> try { ytdlp(come, mp3, posto, respiro, avanza) } catch (e: IOException) {
                    // Il sito può essere cambiato: si riprova una volta con un motore più nuovo.
                    if (!motori.aggiornaPerErrore()) throw e
                    ytdlp(come, mp3, posto, respiro, avanza)
                }
            }
            val f = if (voce.brano != null) musica(preso, voce.brano.con(dati), posto, respiro) else preso
            RandomAccessFile(f, "rw").use { it.fd.sync() }
            sostituisci(File(posto, PRONTO), "${f.length()} ${f.name}")
            return consegna(v, come, f)
        } catch (e: Throwable) {
            posto.deleteRecursively()
            throw e
        }
    }

    private fun pronto(posto: File): File? = runCatching {
        val (byte, nome) = File(posto, PRONTO).readText().split(' ', limit = 2)
        File(posto, nome).takeIf { it.isFile && it.length() == byte.toLong() }
    }.getOrNull()

    private fun consegna(v: Voce, come: Come, f: File): Voce {
        arrivati[v.percorso] = f
        lunghezze[v.percorso] = f.length()
        // Di un elenco di video si conosce il tipo solo alla fine.
        val vera = if (come is Come.Ytdlp && come.formato == null) f.extension else ""
        return v.copy(nome = if (vera.isEmpty()) v.nome else v.nome.substringBeforeLast('.') + "." + vera, dimensione = f.length())
    }

    private suspend fun diretto(x: Come.Diretto, posto: File, respiro: suspend () -> Unit, avanza: (Long) -> Unit): File {
        val video = File(posto, "video")
        scaricaFile(x.indirizzo, x.intestazioni, video, respiro, avanza)
        if (x.audio == null) return video
        val fatti = video.length()
        val audio = File(posto, "audio")
        scaricaFile(x.audio, x.intestazioniAudio, audio, respiro) { avanza(fatti + it) }
        return insieme(video, audio, posto, x.unione ?: "mp4")
    }

    private fun insieme(video: File, audio: File, posto: File, formato: String): File {
        val f = File(posto, "unito.$formato")
        unisci(video, audio, f, formato)
        video.delete()
        audio.delete()
        return f
    }

    private suspend fun musica(preso: File, b: Brano, posto: File, respiro: suspend () -> Unit): File {
        val immagine = b.copertina?.let { u ->
            val i = File(posto, "copertina")
            try { withTimeoutOrNull(20_000) { scaricaFile(u, emptyMap(), i, respiro) {}; copertina(i) } } catch (_: IOException) { null } finally { i.delete() }
        }
        val f = File(posto, "brano.mp3")
        inMp3(preso, f, etichette(b, immagine), respiro)
        preso.delete()
        return f
    }

    /** Il file e ciò che il sito dice del brano. */
    private suspend fun ytdlp(x: Come.Ytdlp, mp3: Boolean, posto: File, respiro: suspend () -> Unit, avanza: (Long) -> Unit): Pair<File, JSONObject?> {
        val r = JSONObject().put("link", x.link).put("cartella", posto.path)
            .put("altezza", x.altezza).put("audio", x.audio).put("mp3", mp3)
        if (x.formato != null) r.put("formato", x.formato).put("unione", x.unione).put("estensione", x.estensione)
        val ordine = File(posto, "ordine.json").apply { writeText(r.toString()) }
        val fine = conPausa(respiro) { motori.esegui("scarica", ordine.path) { if (it.has("fatti")) avanza(it.getLong("fatti")) } }
        val file = fine.optJSONArray("file")?.let { a -> (0 until a.length()).map { File(a.getString(it)) } }.orEmpty()
        if (file.isEmpty() || file.any { !it.isFile || it.parentFile != posto }) throw IOException("file mancante")
        return (if (file.size == 2) insieme(file[0], file[1], posto, fine.getString("unione")) else file.single()) to fine.optJSONObject("brano")
    }

    override fun leggi(percorso: String): InputStream = (arrivati[percorso] ?: throw FileNotFoundException(percorso)).inputStream()

    override fun presi(percorso: String) = indici[percorso]?.let { scaricati(registro.posto(it)) } ?: 0

    override fun consegnato(percorso: String, riuscito: Boolean) {
        val i = indici[percorso] ?: return
        if (riuscito) {
            fatti += i
            registro.fatto(i)
        }
        arrivati.remove(percorso)
        registro.posto(i).deleteRecursively()
    }

    private fun no(): Nothing = throw IOException("sola lettura")
    override fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura = no()
    override fun creaCartella(cartella: String, nome: String): String = no()
    override fun rinomina(percorso: String, nome: String): String = no()
    override fun elimina(percorso: String): Unit = no()

    private companion object { const val PRONTO = "pronto" }
}

/** Un programma esterno non sa fermarsi: in pausa lo si chiude, e alla ripresa continua dai pezzi già scaricati. */
internal suspend fun <T : Any> conPausa(respiro: suspend () -> Unit, azione: suspend () -> T): T {
    while (true) {
        val r = coroutineScope {
            val lavoro = async { azione() }
            while (withTimeoutOrNull(300) { lavoro.join() } == null) {
                if (withTimeoutOrNull(250) { respiro() } == null) { lavoro.cancelAndJoin(); return@coroutineScope null }
            }
            lavoro.await()
        }
        if (r != null) return r
        respiro()
    }
}
