package com.perpetux.explorator.telegram

import org.json.JSONObject

/** Messaggio sponsorizzato che Telegram inserisce in un canale pubblico. [immagine] è un percorso sul telefono. */
data class Annuncio(
    val chat: Long, val messaggio: Long, val titolo: String, val testo: String, val tasto: String, val indirizzo: String,
    val info: String, val consigliato: Boolean, val immagine: String? = null,
)

fun annuncio(chat: Long, m: JSONObject): Annuncio? {
    val c = m.optJSONObject("content") ?: return null
    val s = m.optJSONObject("sponsor")
    val testo = (c.optJSONObject("text") ?: c.optJSONObject("caption"))?.optString("text").orEmpty().trim()
    val titolo = m.optString("title").trim()
    if (titolo.isEmpty() && testo.isEmpty()) return null
    return Annuncio(
        chat, m.getLong("message_id"), titolo, testo, m.optString("button_text").trim(), s?.optString("url").orEmpty(),
        listOf(s?.optString("info").orEmpty(), m.optString("additional_info")).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · "),
        m.optBoolean("is_recommended"),
    )
}

/** Un canale è pubblico se ha un @nome. */
fun pubblico(supergruppo: JSONObject) = (supergruppo.optJSONObject("usernames")?.optJSONArray("active_usernames")?.length() ?: 0) > 0
