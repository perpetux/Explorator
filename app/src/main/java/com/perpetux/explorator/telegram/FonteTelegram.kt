package com.perpetux.explorator.telegram

import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Scrittura
import com.perpetux.explorator.nucleo.Voce
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.AccessDeniedException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

private val FILTRI = listOf("Document", "PhotoAndVideo", "Audio", "Animation", "VoiceAndVideoNote").map { "searchMessagesFilter$it" }

/** Le chat di Telegram come cartelle, in sola lettura. */
class FonteTelegram(val telegram: Telegram, private val indice: Indice) : Fonte {
    override val solaLettura get() = true
    override val occupa get() = true

    private val blocchi = ConcurrentHashMap<Long, ReentrantLock>()
    private val lette = ConcurrentHashMap<Long, Long>()

    // Chat
    fun chat(): List<Chat> = indice.chat()
    fun segnaAperta(cartella: String) = indice.segnaAperta(chatDi(cartella))
    fun esiste(cartella: String) = indice.chat(chatDi(cartella)) != null
    fun nome(cartella: String): String? {
        val chat = chatDi(cartella)
        val a = argomentoDi(cartella)
        return if (a == 0) indice.chat(chat)?.nome else indice.argomenti(chat).firstOrNull { it.first == a }?.second
    }
    fun quanti(cartella: String) = indice.quanti(chatDi(cartella), argomentoDi(cartella))
    fun dimentica() { indice.svuota(); lette.clear() }

    /** Rilegge canali, gruppi e Messaggi salvati, nell'ordine di Telegram. */
    fun aggiornaChat() {
        telegram.aspettaPronto()
        val trovate = LinkedHashMap<Long, Chat>()
        val io = telegram.chiedi(richiesta("getMe")).getLong("id")
        val salvati = telegram.chiedi(richiesta("createPrivateChat", "user_id" to io, "force" to false))
        trovate[salvati.getLong("id")] = Chat(salvati.getLong("id"), "", TipoChat.SALVATI, false, 0, 0)
        for (lista in listOf("chatListMain", "chatListArchive")) {
            val quale = richiesta(lista)
            try { while (true) telegram.chiedi(richiesta("loadChats", "chat_list" to quale, "limit" to 100)) } catch (e: ErroreTelegram) { if (e.codice != 404) throw e }
            val id = telegram.chiedi(richiesta("getChats", "chat_list" to quale, "limit" to 10_000)).getJSONArray("chat_ids")
            for (i in 0 until id.length()) if (id.getLong(i) !in trovate) leggiChat(id.getLong(i), trovate.size)?.let { trovate[it.id] = it }
        }
        indice.salvaChat(trovate.values.toList())
    }

    private fun leggiChat(id: Long, ordine: Int): Chat? {
        val c = telegram.chiedi(richiesta("getChat", "chat_id" to id))
        val tipo = c.getJSONObject("type")
        return when (tipo.getString("@type")) {
            "chatTypeSupergroup" -> {
                val g = telegram.chiedi(richiesta("getSupergroup", "supergroup_id" to tipo.getLong("supergroup_id")))
                Chat(id, c.getString("title"), if (tipo.optBoolean("is_channel")) TipoChat.CANALE else TipoChat.GRUPPO, g.optBoolean("is_forum"), ordine, 0, pubblico(g))
            }
            "chatTypeBasicGroup" -> Chat(id, c.getString("title"), TipoChat.GRUPPO, false, ordine, 0)
            else -> null
        }
    }

    // Annunci
    /** Telegram li mette nei canali; qui si chiedono solo per quelli pubblici. */
    fun conAnnunci(cartella: String) = indice.chat(chatDi(cartella))?.let { it.tipo == TipoChat.CANALE && it.pubblico } == true

    fun annuncio(cartella: String): Annuncio? {
        telegram.aspettaPronto()
        val chat = chatDi(cartella)
        val m = telegram.chiedi(richiesta("getChatSponsoredMessages", "chat_id" to chat)).optJSONArray("messages")?.optJSONObject(0) ?: return null
        val a = annuncio(chat, m) ?: return null
        // Si mostra solo con l'immagine già arrivata.
        return a.copy(immagine = m.optJSONObject("content")?.let(::miniaturaDi)?.let(::arrivata))
    }

    /** TDLib conta un annuncio come visto solo se viene dalla cronologia della chat; altrimenti lo ignora in silenzio. */
    fun visto(a: Annuncio) = telegram.manda(
        richiesta("viewMessages", "chat_id" to a.chat, "message_ids" to JSONArray(listOf(a.messaggio)), "source" to richiesta("messageSourceChatHistory"), "force_read" to false),
    )

    fun toccato(a: Annuncio) =
        telegram.manda(richiesta("clickChatSponsoredMessage", "chat_id" to a.chat, "message_id" to a.messaggio, "is_media_click" to false, "from_fullscreen" to false))

    // Elenco
    override fun elenca(cartella: String): List<Voce> = segui(cartella) {}

    override fun segui(cartella: String, mostra: (List<Voce>) -> Unit): List<Voce> {
        val chat = chatDi(cartella)
        fun ora() = daIndice(chat, cartella)
        val subito = ora()
        if (subito.isNotEmpty()) mostra(subito)
        var ultimo = System.nanoTime()
        try {
            sincronizza(chat) {
                if (System.nanoTime() - ultimo > 600_000_000) { mostra(ora()); ultimo = System.nanoTime() }
            }
        } catch (e: IOException) {
            // Senza rete vale l'elenco già letto, se è intero.
            if (!indice.completa(chat, FILTRI.size)) throw e
        }
        return ora()
    }

    private fun daIndice(chat: Long, cartella: String): List<Voce> {
        val c = indice.chat(chat) ?: throw FileNotFoundException(cartella)
        val a = argomentoDi(cartella)
        val cartelle = if (!c.forum || a != 0) emptyList() else
            indice.argomenti(chat).map { (id, nome, data) -> Voce(percorsoArgomento(chat, id), nome, true, -1, data) }
        return cartelle + nomiUnici(indice.file(chat, if (c.forum) a else null)).map { voce(cartella, it) }
    }

    private fun voce(cartella: String, a: Allegato) = Voce("$cartella/${a.messaggio}~${a.nome}", a.nome, false, a.peso, a.data)

    private fun sincronizza(chat: Long, avanti: () -> Unit) {
        val b = blocchi.getOrPut(chat) { ReentrantLock() }
        b.lockInterruptibly()
        try {
            if (System.currentTimeMillis() - (lette[chat] ?: 0) < 60_000) return
            telegram.aspettaPronto()
            if (indice.chat(chat)?.forum == true) { leggiArgomenti(chat); avanti() }
            FILTRI.indices.forEach { leggiFiltro(chat, it, avanti) }
            lette[chat] = System.currentTimeMillis()
        } finally { b.unlock() }
    }

    private fun leggiArgomenti(chat: Long) {
        val r = mutableListOf<Triple<Int, String, Long>>()
        var data = 0; var messaggio = 0L; var argomento = 0
        while (true) {
            val f = telegram.chiedi(
                richiesta(
                    "getForumTopics", "chat_id" to chat, "query" to "", "icon_custom_emoji_id" to "0", "exclude_open" to false, "exclude_closed" to false,
                    "offset_date" to data, "offset_message_id" to messaggio, "offset_forum_topic_id" to argomento, "limit" to 100,
                ),
            )
            val nuovi = f.getJSONArray("topics").oggetti().filter { x -> r.none { it.first == x.getJSONObject("info").getInt("forum_topic_id") } }
            for (x in nuovi) {
                val i = x.getJSONObject("info")
                val quando = x.optJSONObject("last_message")?.optLong("date") ?: i.optLong("creation_date")
                r += Triple(i.getInt("forum_topic_id"), i.getString("name"), quando * 1000)
            }
            data = f.optInt("next_offset_date"); messaggio = f.optLong("next_offset_message_id"); argomento = f.optInt("next_offset_forum_topic_id")
            if (nuovi.isEmpty() || data == 0 && messaggio == 0L && argomento == 0) break
        }
        indice.salvaArgomenti(chat, r)
    }

    /** Una pagina di risultati; salva i file e restituisce gli id dei messaggi, il punto da cui continuare e il totale. */
    private fun pagina(chat: Long, filtro: Int, da: Long): Triple<List<Long>, Long, Int> {
        val r = telegram.chiedi(
            richiesta(
                "searchChatMessages", "chat_id" to chat, "topic_id" to null, "query" to "", "sender_id" to null,
                "from_message_id" to da, "offset" to 0, "limit" to 100, "filter" to richiesta(FILTRI[filtro]),
            ),
        )
        val m = r.getJSONArray("messages").oggetti()
        indice.salvaFile(chat, filtro, m.mapNotNull(::allegato))
        val poi = r.optLong("next_from_message_id")
        return Triple(m.map { it.getLong("id") }, if (poi == da) 0 else poi, r.optInt("total_count", -1))
    }

    private fun leggiFiltro(chat: Long, filtro: Int, avanti: () -> Unit) {
        var s = indice.segno(chat, filtro)
        var totale = -1
        if (s.fondo != -1L) {
            // Novità: si scende fino all'ultimo messaggio già letto. Interrotta, la prossima volta ricomincia dall'alto.
            var da = 0L
            var cima = s.cima
            do {
                val (id, poi, n) = pagina(chat, filtro, da)
                if (da == 0L) totale = n
                cima = maxOf(cima, id.maxOrNull() ?: 0)
                da = poi
            } while (da > s.cima)
            s = s.copy(cima = cima)
            indice.segna(chat, filtro, s)
            avanti()
        }
        while (s.fondo != 0L) {
            val (id, poi, n) = pagina(chat, filtro, maxOf(0, s.fondo))
            if (s.fondo == -1L) { totale = n; s = s.copy(cima = id.maxOrNull() ?: 0) }
            s = s.copy(fondo = poi)
            indice.segna(chat, filtro, s)
            avanti()
        }
        // Meno file di quanti ne abbiamo: qualcuno è stato cancellato, si rilegge per sapere quale.
        if (totale >= 0 && totale < indice.quantiFiltro(chat, filtro) && totale != s.scarto) {
            val visti = HashSet<Long>()
            var da = 0L
            do { val (id, poi, _) = pagina(chat, filtro, da); visti += id; da = poi } while (da != 0L)
            indice.tieni(chat, filtro, visti)
            indice.segna(chat, filtro, s.copy(scarto = if (indice.quantiFiltro(chat, filtro) > totale) totale else -1))
        }
    }

    // File
    override fun voce(percorso: String): Voce? {
        val m = messaggioDi(percorso) ?: return if (argomentoDi(percorso) == 0) indice.chat(chatDi(percorso))?.let { Voce(percorso, it.nome, true, -1, 0) }
        else nome(percorso)?.let { Voce(percorso, it, true, -1, 0) }
        // Il nome è quello mostrato nell'elenco, che può avere in più il numero del messaggio.
        return indice.file(chatDi(percorso), m)?.let { Voce(percorso, nomeDi(percorso), false, it.peso, it.data) }
    }

    override fun figlio(cartella: String, nome: String) = "$cartella/$nome"

    private fun messaggio(percorso: String): JSONObject {
        val chat = chatDi(percorso)
        val id = messaggioDi(percorso) ?: throw FileNotFoundException(percorso)
        telegram.aspettaPronto()
        return try { telegram.messaggio(chat, id) } catch (e: ErroreTelegram) {
            if (e.codice != 404) throw e
            indice.togli(chat, id)
            throw FileNotFoundException(percorso)
        }
    }

    override fun leggi(percorso: String): InputStream {
        val m = messaggio(percorso)
        // Chi gestisce il canale può vietare di salvare i contenuti.
        if (!m.optBoolean("can_be_saved", true)) throw AccessDeniedException(percorso)
        val f = m.optJSONObject("content")?.let(::fileDi)?.first ?: throw FileNotFoundException(percorso)
        return Scarico(telegram, f)
    }

    /** Percorso sul telefono dell'immagine piccola del file, scaricata se serve. */
    fun miniatura(percorso: String): String? {
        return messaggio(percorso).optJSONObject("content")?.let(::miniaturaDi)?.let(::arrivata)
    }

    /** Percorso sul telefono di un'immagine, dopo averla scaricata se serve. */
    private fun arrivata(f: JSONObject): String? {
        val qui = f.optJSONObject("local")
        if (qui?.optBoolean("is_downloading_completed") == true) return qui.getString("path")
        val r = telegram.chiedi(richiesta("downloadFile", "file_id" to f.getInt("id"), "priority" to 1, "offset" to 0, "limit" to 0, "synchronous" to true))
        return r.getJSONObject("local").let { if (it.optBoolean("is_downloading_completed")) it.getString("path") else null }
    }

    private fun vietato(percorso: String): Nothing = throw AccessDeniedException(percorso)
    override fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura = vietato(cartella)
    override fun creaCartella(cartella: String, nome: String): String = vietato(cartella)
    override fun rinomina(percorso: String, nome: String): String = vietato(percorso)
    override fun elimina(percorso: String) = vietato(percorso)
}
