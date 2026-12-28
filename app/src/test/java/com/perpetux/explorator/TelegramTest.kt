package com.perpetux.explorator

import com.perpetux.explorator.telegram.Allegato
import com.perpetux.explorator.telegram.ErroreTelegram
import com.perpetux.explorator.telegram.allegato
import com.perpetux.explorator.telegram.annuncio
import com.perpetux.explorator.telegram.argomentoDi
import com.perpetux.explorator.telegram.chatDi
import com.perpetux.explorator.telegram.messaggioDi
import com.perpetux.explorator.telegram.miniaturaDi
import com.perpetux.explorator.telegram.nomeDi
import com.perpetux.explorator.telegram.nomiUnici
import com.perpetux.explorator.telegram.pubblico
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelegramTest {
    private fun messaggio(contenuto: String, altro: String = "") = JSONObject("""{"id":5242880,"date":1790000000$altro,"content":$contenuto}""")

    @Test fun percorsi() {
        val f = "tg:/-1001234/t7/5242880~a~b.txt"
        assertEquals(-1001234L, chatDi(f))
        assertEquals(5242880L, messaggioDi(f))
        assertEquals("a~b.txt", nomeDi(f))
        assertEquals(7, argomentoDi("tg:/-1001234/t7"))
        assertEquals(0, argomentoDi("tg:/-1001234"))
        assertNull(messaggioDi("tg:/-1001234/t7"))
        assertEquals("x~y.txt", nomeDi("/sdcard/x~y.txt"))
    }

    @Test fun documento() {
        val a = allegato(
            messaggio("""{"@type":"messageDocument","document":{"file_name":"a/b.pdf","document":{"id":1,"size":10}}}""", ""","topic_id":{"@type":"messageTopicForum","forum_topic_id":3},"can_be_saved":false"""),
        )!!
        assertEquals("a_b.pdf", a.nome)
        assertEquals(10L, a.peso)
        assertEquals(3, a.argomento)
        assertEquals(false, a.salvabile)
    }

    @Test fun fotoSenzaNome() {
        val m = messaggio("""{"@type":"messagePhoto","photo":{"sizes":[{"width":90,"height":60,"photo":{"id":1,"size":5}},{"width":1280,"height":900,"photo":{"id":3,"size":70}},{"width":320,"height":240,"photo":{"id":2,"size":20}}]}}""")
        val a = allegato(m)!!
        assert(Regex("IMG_\\d{8}_\\d{6}_5\\.jpg").matches(a.nome)) { a.nome }
        assertEquals(70L, a.peso)
        assertEquals(2, miniaturaDi(m.getJSONObject("content"))!!.getInt("id"))
    }

    @Test fun audioPrendeIlTitolo() = assertEquals(
        "A - Brano.mp3", allegato(messaggio("""{"@type":"messageAudio","audio":{"file_name":"","performer":"A","title":"Brano","audio":{"id":1,"size":0}}}"""))!!.nome,
    )

    @Test fun nomeCheSiLeggeAlContrario() = assertEquals(
        "fotogpj.apk", allegato(messaggio("""{"@type":"messageDocument","document":{"file_name":"foto\u202Egpj.apk","document":{"id":1,"size":1}}}"""))!!.nome,
    )

    @Test fun testoNonEUnFile() = assertNull(allegato(messaggio("""{"@type":"messageText","text":{}}""")))

    @Test fun annunci() {
        val a = annuncio(5, JSONObject("""{"message_id":9,"title":"T","button_text":"Apri","is_recommended":true,"additional_info":"b","sponsor":{"url":"https://example.com","info":"a"},"content":{"@type":"messagePhoto","caption":{"text":" x "}}}"""))!!
        assertEquals("x", a.testo)
        assertEquals("a · b", a.info)
        assertEquals("https://example.com", a.indirizzo)
        assertEquals(true, a.consigliato)
        assertNull(annuncio(5, JSONObject("""{"message_id":9,"content":{"@type":"messageText"}}""")))
    }

    @Test fun canalePubblico() {
        assertEquals(true, pubblico(JSONObject("""{"usernames":{"active_usernames":["a"]}}""")))
        assertEquals(false, pubblico(JSONObject("""{"usernames":{"active_usernames":[]}}""")))
        assertEquals(false, pubblico(JSONObject("""{"usernames":null}""")))
    }

    @Test fun nomiUgualiRestanoDistinti() {
        fun a(m: Long, n: String) = Allegato(m shl 20, 0, n, 1, 0, true)
        assertEquals(listOf("a.txt", "A [2].txt", "b"), nomiUnici(listOf(a(3, "b"), a(2, "A.txt"), a(1, "a.txt"))).map { it.nome })
    }

    @Test fun attesaChiestaDaTelegram() {
        assertEquals(37, ErroreTelegram(429, "Too Many Requests: retry after 37").attesa)
        assertNull(ErroreTelegram(400, "CHAT_1").attesa)
    }
}
