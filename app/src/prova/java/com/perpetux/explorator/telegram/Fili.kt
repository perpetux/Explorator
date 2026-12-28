package com.perpetux.explorator.telegram

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Un Telegram finto con le stesse risposte di TDLib: solo per le prove, non sta nell'app distribuita. */
fun filoTelegram(): Filo? = object : Filo {
    override val id = 1
    override val chiave = "prova"
    private val coda = LinkedBlockingQueue<String>()
    private val dove = File(System.getProperty("java.io.tmpdir")!!, "finto").apply { mkdirs() }
    private val entrato = File(dove, "entrato")
    private var clienti = 0
    private var chatCaricate = false
    private val annullati = HashSet<Int>()

    override fun nuovo(): Int { chatCaricate = false; return ++clienti }
    override fun ricevi(secondi: Double): String? = coda.poll((secondi * 1000).toLong(), TimeUnit.MILLISECONDS)

    private fun o(vararg c: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in c) put(k, v) }
    private fun stato(client: Int, s: String) =
        coda.put("""{"@type":"updateAuthorizationState","authorization_state":{"@type":"authorizationState$s"},"@client_id":$client}""")

    override fun manda(client: Int, richiesta: String) {
        val q = JSONObject(richiesta)
        val extra = q.optString("@extra")
        fun dai(r: JSONObject) { if (extra.isNotEmpty()) coda.put(r.put("@extra", extra).put("@client_id", client).toString()) }
        fun errore(codice: Int, testo: String) = dai(o("@type" to "error", "code" to codice, "message" to testo))
        val bene = o("@type" to "ok")
        when (q.getString("@type")) {
            "getOption" -> { dai(bene); stato(client, "WaitTdlibParameters") }
            "setTdlibParameters" -> { dai(bene); stato(client, if (entrato.exists()) "Ready" else "WaitPhoneNumber") }
            "setAuthenticationPhoneNumber" -> if (q.getString("phone_number").length < 8) errore(400, "PHONE_NUMBER_INVALID") else { dai(bene); stato(client, "WaitCode") }
            "checkAuthenticationCode" -> if (q.getString("code") != "12345") errore(400, "PHONE_CODE_INVALID") else { dai(bene); stato(client, "WaitPassword") }
            "checkAuthenticationPassword" -> if (q.getString("password") != "prova") errore(400, "PASSWORD_HASH_INVALID") else { entrato.createNewFile(); dai(bene); stato(client, "Ready") }
            "logOut" -> { entrato.delete(); dai(bene); stato(client, "LoggingOut"); stato(client, "Closed") }
            "close" -> { dai(bene); stato(client, "Closing"); stato(client, "Closed") }
            "getMe" -> dai(o("@type" to "user", "id" to 7))
            "createPrivateChat" -> dai(o("@type" to "chat", "id" to 7))
            "loadChats" -> if (chatCaricate) errore(404, "Not Found") else { chatCaricate = true; dai(bene) }
            "getChats" -> dai(o("@type" to "chats", "chat_ids" to JSONArray(if (q.getJSONObject("chat_list").getString("@type") == "chatListMain") (1L..30L).toList() else emptyList())))
            "getChat" -> q.getLong("chat_id").let { dai(o("@type" to "chat", "id" to it, "title" to nomeChat(it), "type" to o("@type" to "chatTypeSupergroup", "supergroup_id" to it, "is_channel" to (it != 3L)))) }
            "getSupergroup" -> dai(o("@type" to "supergroup", "usernames" to (if (q.getLong("supergroup_id") == 1L) o("active_usernames" to JSONArray(listOf("fumetti"))) else null), "is_forum" to (q.getLong("supergroup_id") == 3L)))
            "getForumTopics" -> dai(
                o(
                    "@type" to "forumTopics", "next_offset_date" to 0, "next_offset_message_id" to 0, "next_offset_forum_topic_id" to 0,
                    "topics" to JSONArray(listOf("Mappe", "Ricette").mapIndexed { i, n -> o("info" to o("forum_topic_id" to i + 5, "name" to n, "creation_date" to 1_790_000_000)) }),
                ),
            )
            "searchChatMessages" -> thread {
                Thread.sleep(150)
                val tutti = messaggi(q.getLong("chat_id"), q.getJSONObject("filter").getString("@type").removePrefix("searchMessagesFilter"))
                val da = q.getLong("from_message_id")
                val resto = tutti.filter { da == 0L || it.getLong("id") < da }
                val ora = resto.take(100)
                dai(o("@type" to "foundChatMessages", "total_count" to tutti.size, "messages" to JSONArray(ora), "next_from_message_id" to if (resto.size > 100) ora.last().getLong("id") else 0))
            }
            "getChatSponsoredMessages" -> dai(
                o(
                    "@type" to "sponsoredMessages", "messages_between" to 0,
                    "messages" to JSONArray(listOf(o(
                        "message_id" to 77, "title" to "Annuncio di prova", "button_text" to "Apri il sito", "sponsor" to o("url" to "https://example.com", "info" to ""),
                        "content" to o("@type" to "messageText", "text" to o("text" to "Testo dell'annuncio")),
                    ))),
                ),
            )
            "viewMessages" -> { android.util.Log.i("Finto", "visto ${q.getJSONArray("message_ids")} ${q.getJSONObject("source").getString("@type")}"); dai(bene) }
            "getMessage" -> listOf("Document", "PhotoAndVideo").flatMap { messaggi(q.getLong("chat_id"), it) }.firstOrNull { it.getLong("id") == q.getLong("message_id") }
                .let { if (it == null) errore(404, "Not Found") else dai(it) }
            "downloadFile" -> scarica(client, q.getInt("file_id"), q.getBoolean("synchronous"), ::dai)
            "cancelDownloadFile" -> { synchronized(annullati) { annullati += q.getInt("file_id") }; dai(bene) }
            "deleteFile" -> { File(dove, "${q.getInt("file_id")}").delete(); dai(bene) }
            else -> dai(bene)
        }
    }

    private fun nomeChat(id: Long) = when (id) { 1L -> "Fumetti"; 2L -> "Fotografie"; 3L -> "Gruppo di prova"; 4L -> "Riservato"; else -> "Canale $id" }

    private fun peso(file: Int) = if (file % 100_000 == 1) 3_000_000L else 200_000L

    private fun file(id: Int, arrivati: Long, finito: Boolean) = o(
        "@type" to "file", "id" to id, "size" to peso(id),
        "local" to o("path" to File(dove, "$id").path, "is_downloading_active" to !finito, "is_downloading_completed" to finito, "download_offset" to 0, "downloaded_prefix_size" to arrivati),
    )

    private fun messaggi(chat: Long, filtro: String): List<JSONObject> = when {
        filtro == "Document" && chat != 2L -> (if (chat == 3L) 4 else if (chat == 1L) 250 else 3) downTo 1
        filtro == "PhotoAndVideo" && chat == 2L -> 40 downTo 1
        else -> IntRange.EMPTY
    }.map { n ->
        val id = (chat * 100_000).toInt() + n
        // Due file con lo stesso nome, come capita nei canali.
        val nome = if (n == 2) "Numero 001.cbz" else "Numero %03d.cbz".format(n)
        val f = file(id, 0, false).apply { getJSONObject("local").put("is_downloading_active", false) }
        o(
            "id" to n * 1_048_576L, "date" to 1_790_000_000 + n * 3600, "can_be_saved" to (chat != 4L),
            "topic_id" to if (chat == 3L) o("@type" to "messageTopicForum", "forum_topic_id" to 5 + n % 2) else null,
            "content" to if (chat == 2L) o("@type" to "messagePhoto", "photo" to o("sizes" to JSONArray(listOf(o("width" to 800, "height" to 600, "photo" to f)))))
            else o("@type" to "messageDocument", "document" to o("file_name" to nome, "document" to f)),
        )
    }

    private fun scarica(client: Int, id: Int, aspetta: Boolean, dai: (JSONObject) -> Unit) {
        val arrivo = File(dove, "$id")
        if (arrivo.length() == peso(id)) return dai(file(id, peso(id), true))
        synchronized(annullati) { annullati -= id }
        if (!aspetta) dai(file(id, 0, false))
        thread {
            if (id / 100_000 == 2) {
                val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
                Canvas(b).drawColor(Color.HSVToColor(floatArrayOf(id * 47f % 360, .45f, .8f)))
                val dati = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
                arrivo.writeBytes(dati.copyOf(peso(id).toInt()))
            } else arrivo.outputStream().use { u ->
                var fatti = 0L
                while (fatti < peso(id)) {
                    if (synchronized(annullati) { id in annullati }) return@thread
                    val n = minOf(100_000L, peso(id) - fatti).toInt()
                    u.write(ByteArray(n) { ((fatti + it) % 251).toByte() })
                    fatti += n
                    Thread.sleep(80)
                    if (fatti < peso(id)) coda.put(o("@type" to "updateFile", "file" to file(id, fatti, false), "@client_id" to client).toString())
                }
            }
            val f = file(id, peso(id), true)
            coda.put(o("@type" to "updateFile", "file" to f, "@client_id" to client).toString())
            if (aspetta) dai(f)
        }
    }
}
