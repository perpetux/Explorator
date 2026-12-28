package com.perpetux.explorator.link

import com.perpetux.explorator.salva.nomeSicuro
import org.json.JSONObject

/** Come si prende un file trovato in una pagina. */
sealed interface Come {
    /** Indirizzo del file; con [audio] sono due file da unire in [unione]. */
    data class Diretto(
        val indirizzo: String, val intestazioni: Map<String, String> = emptyMap(),
        val audio: String? = null, val intestazioniAudio: Map<String, String> = emptyMap(), val unione: String? = null,
    ) : Come

    /** Lo scarica yt-dlp dalla pagina [link]. Senza [formato], o se non c'è più, sceglie il migliore entro [altezza] (0: nessun limite). */
    data class Ytdlp(
        val link: String, val formato: String? = null, val unione: String? = null, val estensione: String? = null,
        val altezza: Int = 0, val audio: Boolean = false,
    ) : Come
}

/** [byte] è -1 se non si sa. [altezza] è 0 per ciò che non è un video. Con [mp3] l'audio preso in quel modo va convertito. */
data class Formato(val nome: String, val estensione: String, val byte: Long, val audio: Boolean, val altezza: Int, val come: Come, val mp3: Boolean = false)

data class Oggetto(val nome: String, val estensione: String, val tipo: String, val miniatura: String?, val come: Come)

data class Sottotitolo(val lingua: String, val nome: String, val automatico: Boolean, val estensione: String, val indirizzo: String)

/** Contenuto di una pagina: un file in uno o più [formati], oppure più [oggetti]. */
data class Trovato(
    val titolo: String, val miniatura: String?, val formati: List<Formato>, val oggetti: List<Oggetto>, val sottotitoli: List<Sottotitolo>,
    val conMp3: Boolean = true,
) {
    val vuoto get() = formati.isEmpty() && oggetti.isEmpty()
    /** Negli elenchi la qualità si sceglie per tutti insieme: altezza del video, 0 la migliore, oppure [MP3] o [AUDIO]. */
    val qualita: List<Int> get() {
        val o = oggetti.mapNotNull { it.come as? Come.Ytdlp }
        return if (o.isEmpty()) emptyList() else (if (o.all { it.audio }) emptyList() else listOf(0, 1080, 720, 480)) + (if (conMp3) listOf(MP3) else emptyList()) + AUDIO
    }

    companion object { const val AUDIO = -1; const val MP3 = -2 }
}

private fun JSONObject.testo(k: String) = if (isNull(k)) null else optString(k).ifBlank { null }
private fun JSONObject.elenco(k: String) = optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
private fun JSONObject.mappa(k: String) = optJSONObject(k)?.let { o -> o.keys().asSequence().associateWith { o.optString(it) } }.orEmpty()
private fun JSONObject.lungo(k: String) = if (isNull(k)) -1 else optLong(k, -1)
private fun estensione(s: String?) = s.orEmpty().lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(8)
private fun pagina(s: String?) = s?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }

private fun diretto(f: JSONObject): Come.Diretto? = pagina(f.testo("media_url"))?.let {
    Come.Diretto(it, f.mappa("http_headers"), pagina(f.testo("audio_media_url")), f.mappa("audio_http_headers"), f.testo("mux_format"))
}

/** L'audio migliore; se la pagina ha solo video interi, quello più leggero. */
private fun perMp3(formati: List<Formato>): Formato? {
    val audio = formati.filter { it.audio }
    if (audio.any { it.estensione == "mp3" }) return null
    val f = audio.firstOrNull { it.estensione == "m4a" } ?: audio.firstOrNull() ?: formati.lastOrNull() ?: return null
    val come = if (f.come is Come.Diretto && f.come.audio != null) Come.Diretto(f.come.audio, f.come.intestazioniAudio) else f.come
    return Formato("MP3", "mp3", -1, true, 0, come, true)
}

/** Ciò che dice il sito vale più di quello che si sapeva dall'elenco. */
fun Brano.con(d: JSONObject?) = if (d == null) this else Brano(
    d.testo("titolo") ?: titolo, d.testo("artista") ?: artista, d.testo("album") ?: album, traccia, pagina(d.testo("copertina")) ?: copertina,
)

/** Legge la risposta dell'estrattore di UniDown per la pagina [link]; [mp3] se si può convertire. */
fun leggiTrovato(d: JSONObject, link: String, mp3: Boolean = true): Trovato {
    val ytdlp = d.optString("extractor") == "yt_dlp"
    val titolo = d.testo("title") ?: "File"
    // Il primo di ogni qualità è il migliore: gli altri sono varianti dello stesso video.
    val conAudio = d.elenco("formats").any { it.optBoolean("has_audio") }
    val trovati = d.elenco("formats").filter { it.optString("category") != "video_only" }.mapNotNull { f ->
        val id = f.optString("format_id")
        val est = estensione(f.testo("ext")).ifEmpty { "mp4" }
        val audio = f.optString("category") == "audio"
        val altezza = if (f.isNull("height")) 0 else f.optInt("height")
        val come = if (ytdlp && id != "original") Come.Ytdlp(link, id, f.testo("mux_format"), est, altezza, audio) else diretto(f) ?: return@mapNotNull null
        val veloce = f.optDouble("fps", 0.0).takeIf { it > 30 }?.toInt()?.toString().orEmpty()
        val qualita = if (audio) f.optDouble("abr", 0.0).takeIf { it > 0 }?.let { "${it.toInt()} kbps" } else if (altezza > 0) "${altezza}p$veloce" else null
        Formato(listOfNotNull(qualita, est.uppercase()).joinToString(" · "), est, f.lungo("filesize_bytes"), audio, altezza, come)
    }.distinctBy { if (it.audio) "a" + it.estensione else it.nome.substringBefore(" · ") }
    val formati = trovati.filter { !it.audio } + listOfNotNull(if (mp3 && conAudio) perMp3(trovati) else null) + trovati.filter { it.audio }
    val oggetti = d.elenco("items").filter { it.optBoolean("is_available", true) }.mapNotNull { o ->
        val tipo = o.optString("media_type")
        val dentro = o.elenco("formats").firstOrNull { it.optString("category") != "video_only" }
        val est = estensione(dentro?.testo("ext") ?: o.testo("ext"))
        val indirizzo = pagina(o.testo("url"))
        val come = when {
            dentro != null -> diretto(dentro)
            indirizzo == null -> null
            ytdlp && est.isEmpty() -> Come.Ytdlp(indirizzo, audio = tipo == "audio")
            else -> Come.Diretto(indirizzo, o.mappa("http_headers"))
        } ?: return@mapNotNull null
        val ripiego = when (tipo) { "audio" -> "m4a"; "image" -> "jpg"; "gif" -> "gif"; else -> "mp4" }
        Oggetto(o.testo("title") ?: titolo, est.ifEmpty { ripiego }, tipo, pagina(o.testo("thumbnail_url")), come)
    }
    val sottotitoli = d.elenco("subtitles").mapNotNull { s ->
        val u = pagina(s.testo("url")) ?: return@mapNotNull null
        Sottotitolo(s.optString("language"), s.testo("language_name") ?: s.optString("language"), s.optBoolean("is_auto"), estensione(s.testo("ext")).ifEmpty { "vtt" }, u)
    }
    return Trovato(titolo, pagina(d.testo("thumbnail_url")), formati, oggetti, sottotitoli, mp3)
}

/** Quelli scritti da una persona prima degli automatici; nella lingua del telefono, altrimenti in inglese. */
fun Trovato.sottotitolo(lingua: String): Sottotitolo? = listOf(false, true).firstNotNullOfOrNull { auto ->
    val s = sottotitoli.filter { it.automatico == auto }
    fun di(l: String) = s.firstOrNull { it.lingua.substringBefore('-') == l }
    di(lingua) ?: di("en") ?: s.firstOrNull().takeIf { !auto }
}

/** Nome di file da un titolo. */
fun nomeDaTitolo(titolo: String, estensione: String): String =
    nomeSicuro(titolo.replace('/', '-').replace('\\', '-').replace('\n', ' ').take(120), "File") + if (estensione.isEmpty()) "" else ".$estensione"

private val LINK = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

/** Primo indirizzo nel testo condiviso: molte app ci mettono intorno una frase. */
fun linkNel(testo: String): String? =
    LINK.find(testo)?.value?.trimEnd('.', ',', ';', ':', '!', ')', ']', '»', '\'')?.takeIf { it.length > 10 }
