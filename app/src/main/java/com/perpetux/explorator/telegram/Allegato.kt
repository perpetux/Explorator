package com.perpetux.explorator.telegram

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** File dentro un messaggio. [peso] è -1 se Telegram non lo dice. */
data class Allegato(
    val messaggio: Long, val argomento: Int, val nome: String, val peso: Long, val data: Long, val salvabile: Boolean,
)

/** Il file di un messaggio e il nome che ha, vuoto se Telegram non ne conserva uno. */
fun fileDi(contenuto: JSONObject): Pair<JSONObject, String>? {
    fun preso(tipo: String, campo: String = tipo) = contenuto.optJSONObject(tipo)?.let { x -> x.optJSONObject(campo)?.to(x.optString("file_name")) }
    return when (contenuto.optString("@type")) {
        "messageDocument" -> preso("document")
        "messageVideo" -> preso("video")
        "messageAnimation" -> preso("animation")
        "messageVoiceNote" -> preso("voice_note", "voice")
        "messageVideoNote" -> preso("video_note", "video")
        "messageAudio" -> preso("audio")?.let { (f, nome) ->
            val a = contenuto.getJSONObject("audio")
            val titolo = listOf(a.optString("performer"), a.optString("title")).filter { it.isNotBlank() }.joinToString(" - ")
            f to nome.ifBlank { if (titolo.isEmpty()) "" else "$titolo.mp3" }
        }
        // Di una foto Telegram tiene più misure: l'originale è la più grande.
        "messagePhoto" -> misure(contenuto).maxByOrNull { it.optInt("width") * it.optInt("height") }?.optJSONObject("photo")?.to("")
        else -> null
    }
}

private fun misure(contenuto: JSONObject): List<JSONObject> {
    val s = contenuto.optJSONObject("photo")?.optJSONArray("sizes") ?: return emptyList()
    return List(s.length()) { s.getJSONObject(it) }
}

/** Immagine piccola del messaggio, quando c'è ed è un'immagine ferma. */
fun miniaturaDi(contenuto: JSONObject): JSONObject? {
    if (contenuto.optString("@type") == "messagePhoto") {
        val m = misure(contenuto).sortedBy { it.optInt("width") }
        return (m.firstOrNull { minOf(it.optInt("width"), it.optInt("height")) >= 240 } ?: m.lastOrNull())?.optJSONObject("photo")
    }
    val t = listOf("document", "video", "animation", "video_note").firstNotNullOfOrNull { contenuto.optJSONObject(it)?.optJSONObject("thumbnail") }
        ?: contenuto.optJSONObject("audio")?.optJSONObject("album_cover_thumbnail") ?: return null
    val tipo = t.optJSONObject("format")?.optString("@type")
    return if (tipo in listOf("thumbnailFormatJpeg", "thumbnailFormatPng", "thumbnailFormatWebp")) t.optJSONObject("file") else null
}

/** Caratteri che scrivono al contrario: "foto\u202Egpj.apk" sembrerebbe un'immagine. */
private val INVERSI = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")

private val prefissi = mapOf(
    "messagePhoto" to ("IMG" to "jpg"), "messageVideo" to ("VID" to "mp4"), "messageVideoNote" to ("VID" to "mp4"),
    "messageAnimation" to ("GIF" to "mp4"), "messageVoiceNote" to ("AUD" to "ogg"), "messageAudio" to ("AUD" to "mp3"),
)

fun allegato(m: JSONObject): Allegato? {
    val c = m.optJSONObject("content") ?: return null
    val (f, dato) = fileDi(c) ?: return null
    val id = m.getLong("id")
    val data = m.optLong("date") * 1000
    val pulito = dato.replace(INVERSI, "").replace(Regex("[/\\\\\\p{Cntrl}]"), "_").trim()
    val nome = if (pulito.isNotEmpty() && pulito != "." && pulito != "..") pulito else {
        // Numero del messaggio compreso: le foto di un album hanno tutte la stessa ora.
        val (prefisso, estensione) = prefissi[c.optString("@type")] ?: ("FILE" to "bin")
        "${prefisso}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(data))}_${numero(id)}.$estensione"
    }
    return Allegato(
        id, m.optJSONObject("topic_id")?.optInt("forum_topic_id") ?: 0, nome, f.optLong("size").let { if (it > 0) it else -1 }, data,
        m.optBoolean("can_be_saved", true),
    )
}

/** Numero del messaggio come nei link di Telegram. */
fun numero(messaggio: Long) = messaggio shr 20

/**
 * In un canale più file possono avere lo stesso nome, in una cartella no: copiandoli uno coprirebbe l'altro.
 * Il più vecchio tiene il suo, gli altri prendono il numero del messaggio.
 */
fun nomiUnici(voci: List<Allegato>): List<Allegato> {
    val visti = HashSet<String>()
    return voci.sortedBy { it.messaggio }.map {
        if (visti.add(it.nome.lowercase())) it else {
            val punto = it.nome.lastIndexOf('.').let { p -> if (p > 0) p else it.nome.length }
            it.copy(nome = it.nome.substring(0, punto) + " [${numero(it.messaggio)}]" + it.nome.substring(punto)).also { n -> visti.add(n.nome.lowercase()) }
        }
    }
}
