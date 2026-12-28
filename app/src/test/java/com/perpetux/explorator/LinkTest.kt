package com.perpetux.explorator

import com.perpetux.explorator.link.Come
import com.perpetux.explorator.link.Rifiutato
import com.perpetux.explorator.link.Trovato
import com.perpetux.explorator.link.conPausa
import com.perpetux.explorator.link.leggiPyPI
import com.perpetux.explorator.link.leggiRegole
import com.perpetux.explorator.link.leggiRilascio
import com.perpetux.explorator.link.leggiTrovato
import com.perpetux.explorator.link.linkNel
import com.perpetux.explorator.link.nomeDaRisposta
import com.perpetux.explorator.link.nomeDaTitolo
import com.perpetux.explorator.link.postInstagram
import com.perpetux.explorator.link.scaricaFile
import com.perpetux.explorator.link.sonda
import com.perpetux.explorator.link.sottotitolo
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Motore
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.nucleo.Voce
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random

/** Scaricare da link: risposte dell'estrattore, aggiornamento dei motori, rete che cade. */
class LinkTest {
    @get:Rule val t = TemporaryFolder()
    private val chiamate = AtomicInteger()
    private val dati = Random(7).nextBytes(20 * 1024 * 1024 + 13)
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val qui get() = "http://127.0.0.1:${server.localPort}"

    @Before fun accendi() { thread(isDaemon = true) { runCatching { while (true) server.accept().let { thread(isDaemon = true) { runCatching { it.use(::rispondi) } } } } } }
    @After fun spegni() = server.close()

    private fun rispondi(s: Socket) {
        val righe = s.getInputStream().bufferedReader().let { i -> generateSequence { i.readLine()?.ifEmpty { null } }.toList() }
        val percorso = righe[0].split(' ')[1]
        fun manda(stato: String, testa: String = "") = s.getOutputStream().apply { write("HTTP/1.1 $stato\r\n${testa}Connection: close\r\n\r\n".toByteArray()) }
        val n = chiamate.incrementAndGet()
        if (percorso == "/no") { manda("403 No", "Content-Length: 0\r\n"); return }
        if (percorso == "/vai") { manda("302 Vai", "Location: /pezzi\r\nContent-Length: 0\r\n"); return }
        val corpo = if (percorso == "/piccolo") ByteArray(5) { 1 } else dati
        val r = righe.firstNotNullOfOrNull { Regex("Range: bytes=(\\d+)-(\\d*)", RegexOption.IGNORE_CASE).matchEntire(it) }?.takeIf { percorso != "/intero" }
        val da = r?.groupValues?.get(1)?.toInt() ?: 0
        val a = r?.groupValues?.get(2)?.toIntOrNull() ?: (corpo.size - 1)
        val lungo = a - da + 1
        val testa = "Content-Type: application/pdf\r\nContent-Length: $lungo\r\n" + if (r != null) "Content-Range: bytes $da-$a/${corpo.size}\r\n" else ""
        // "/cade": una risposta su due si interrompe a metà.
        manda(if (r != null) "206 Parte" else "200 OK", testa).write(corpo, da, if (percorso == "/cade" && n % 2 == 0) lungo / 2 else lungo)
    }

    private fun prendi(p: String) = runBlocking {
        val f = t.newFile()
        var ultimo = 0L
        scaricaFile(qui + p, emptyMap(), f, {}) { ultimo = maxOf(ultimo, it) }
        assertEquals(f.length(), ultimo)
        f.readBytes()
    }

    @Test fun aPezzi() { assertArrayEquals(dati, prendi("/pezzi")); assertTrue(chiamate.get() >= 5) }
    @Test fun reteCheCade() = assertArrayEquals(dati, prendi("/cade"))
    @Test fun serverSenzaPezzi() = assertArrayEquals(dati, prendi("/intero"))
    @Test fun rimando() = assertArrayEquals(dati, prendi("/vai"))
    @Test fun piccolo() = assertEquals(5, prendi("/piccolo").size)

    @Test fun rifiutoSenzaInsistere() {
        assertThrows(Rifiutato::class.java) { prendi("/no") }
        assertEquals(1, chiamate.get())
    }

    @Test fun sondaDiceTutto() = runBlocking {
        val s = sonda("$qui/pezzi")
        assertEquals(dati.size.toLong(), s.byte); assertEquals("application/pdf", s.tipo); assertEquals("pezzi", s.nome)
    }

    @Test fun nomi() {
        assertEquals("caffè a.pdf", nomeDaRisposta("attachment; filename=x.pdf; filename*=UTF-8''caff%C3%A8%20a.pdf", "https://e.com/z"))
        assertEquals("a b.pdf", nomeDaRisposta(null, "https://e.com/d/a%20b.pdf?x=/1"))
        assertEquals("passwd", nomeDaRisposta("attachment; filename=\"../../etc/passwd\"", "https://e.com/"))
        assertEquals("File", nomeDaRisposta(null, "https://e.com/"))
        assertEquals("AC-DC_ live.mp4", nomeDaTitolo("AC/DC: live", "mp4"))
    }

    @Test fun linkInUnaFrase() {
        assertEquals("https://e.com/a?b=1", linkNel("Guarda qui: https://e.com/a?b=1, bello!"))
        assertNull(linkNel("javascript:alert(1)")); assertNull(linkNel("niente"))
    }

    @Test fun instagram() {
        assertEquals("CqIbCzYMi5C", postInstagram("https://www.instagram.com/utente/p/CqIbCzYMi5C/?igsh=x")!!.first)
        assertEquals("64", postInstagram("https://instagram.com/reel/BA/")!!.second)
        assertNull(postInstagram("https://www.instagram.com/utente/"))
    }

    private fun formato(id: String, cat: String, h: Int?, est: String, unione: String? = null) = JSONObject()
        .put("format_id", id).put("category", cat).put("height", h ?: JSONObject.NULL).put("ext", est).put("media_url", "https://e.com/$id").put("has_audio", cat != "video_only")
        .put("mux_format", unione ?: JSONObject.NULL).put("filesize_bytes", JSONObject.NULL).put("audio_media_url", JSONObject.NULL)

    @Test fun formatiDiVideo() {
        val d = JSONObject().put("extractor", "yt_dlp").put("title", "A").put("thumbnail_url", JSONObject.NULL)
            .put("formats", listOf(formato("137+140", "video_audio", 1080, "mp4", "mp4"), formato("248+251", "video_audio", 1080, "webm", "webm"), formato("22", "video_audio", 720, "mp4"), formato("140", "audio", null, "m4a"), formato("137", "video_only", 1080, "mp4")))
            .put("subtitles", listOf(JSONObject().put("language", "en").put("ext", "vtt").put("url", "https://e.com/en"), JSONObject().put("language", "it").put("is_auto", true).put("url", "https://e.com/it")))
        val t = leggiTrovato(JSONObject(d.toString()), "https://e.com/v")
        assertEquals(listOf("1080p · MP4", "720p · MP4", "MP3", "M4A"), t.formati.map { it.nome })
        assertEquals(Come.Ytdlp("https://e.com/v", "137+140", "mp4", "mp4", 1080), t.formati[0].come)
        assertEquals(-1L, t.formati[0].byte)
        assertEquals(Come.Ytdlp("https://e.com/v", "140", null, "m4a", 0, true), t.formati[2].come); assertTrue(t.formati[2].mp3)
        assertEquals(listOf("1080p · MP4", "720p · MP4", "M4A"), leggiTrovato(JSONObject(d.toString()), "https://e.com/v", false).formati.map { it.nome })
        assertNull(t.miniatura)
        assertEquals("en", t.sottotitolo("it")!!.lingua)
    }

    @Test fun elementi() {
        val o = { tipo: String, est: String?, u: String -> JSONObject().put("title", "x").put("media_type", tipo).put("ext", est ?: JSONObject.NULL).put("url", u).put("is_available", true) }
        fun leggi(m: String, vararg x: JSONObject) = leggiTrovato(JSONObject(JSONObject().put("extractor", m).put("title", "A").put("items", x.asList()).toString()), "https://e.com")
        val foto = leggi("yt_dlp", o("image", "jpg", "https://e.com/1.jpg"), o("image", "jpg", "file:///data/x"))
        assertEquals(1, foto.oggetti.size)
        assertTrue(foto.oggetti[0].come is Come.Diretto); assertTrue(foto.qualita.isEmpty())
        val video = leggi("yt_dlp", o("video", null, "https://e.com/v1"))
        assertEquals(listOf(0, 1080, 720, 480, Trovato.MP3, Trovato.AUDIO), video.qualita)
    }

    @Test fun soloFontiUfficiali() {
        val f = { u: String, d: String -> JSONObject().put("tag_name", "1").put("assets", listOf(JSONObject().put("name", "yt-dlp").put("browser_download_url", u).put("digest", d))).let { JSONObject(it.toString()) } }
        assertEquals("ab", leggiRilascio(f("https://github.com/yt-dlp/yt-dlp/releases/download/1/yt-dlp", "sha256:ab")).second.impronta)
        assertThrows(IOException::class.java) { leggiRilascio(f("https://e.com/yt-dlp", "sha256:ab")) }
        assertThrows(IOException::class.java) { leggiRilascio(f("https://github.com/yt-dlp/yt-dlp/releases/download/1/yt-dlp", "")) }
        val p = JSONObject("""{"info":{"version":"2"},"urls":[{"filename":"a-2-py3-none-any.whl","url":"https://e.com/a","digests":{"sha256":"c"}}]}""")
        assertThrows(IOException::class.java) { leggiPyPI(p) }
    }

    @Test fun regoleSoloFirmate() {
        val k = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val b = java.util.Base64.getEncoder()
        val pubblica = b.encodeToString(k.public.encoded)
        fun firma(t: String) = java.security.Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(t.toByteArray()); b.encodeToString(sign()) }
        fun testo(p: Int, vararg n: String) = JSONObject().put("numero", 5).put("protocollo", p).put("file", JSONObject(n.associateWith { "x" })).toString()
        val buono = testo(1, "ponte.py", "android_extractor.py", "instagram.js")
        assertEquals(5, leggiRegole(buono.toByteArray(), firma(buono) + "\n", pubblica).numero)
        fun no(t: String, f: String, c: String = pubblica) { assertThrows(IOException::class.java) { leggiRegole(t.toByteArray(), f, c) } }
        no("$buono ", firma(buono)); no(buono, "???"); no(buono, "")
        no(buono, firma(buono), com.perpetux.explorator.link.Regole.CHIAVE)
        testo(2, "ponte.py", "android_extractor.py", "instagram.js").let { no(it, firma(it)) }
        testo(1, "ponte.py", "android_extractor.py", "../x").let { no(it, firma(it)) }
    }

    /** Se REGOLE indica una cartella, controlla con la chiave dell'app ciò che ha firmato lo strumento. */
    @Test fun regoleVere() {
        val d = java.io.File(System.getenv("REGOLE") ?: return)
        assertTrue(leggiRegole(java.io.File(d, "regole.json").readBytes(), java.io.File(d, "regole.firma").readText()).numero >= 1)
        println("regole vere verificate")
    }

    @Test fun pausaFermaERiprende() = runBlocking {
        val pausa = MutableStateFlow(false)
        val avvii = AtomicInteger()
        launch { delay(400); pausa.value = true; delay(900); pausa.value = false }
        val r = conPausa({ if (pausa.value) pausa.first { !it } }) { if (avvii.incrementAndGet() == 1) awaitCancellation() else "fatto" }
        assertEquals("fatto", r); assertEquals(2, avvii.get())
    }

    /** Una fonte che scarica: nome e dimensione veri si sanno solo dopo. */
    private fun scaricante(rotta: Boolean = false) = object : Fonte by FonteLocale {
        override fun voce(percorso: String) = Voce(percorso, "video.mp4", false, if (pronta) 4 else -1, 0)
        var pronta = false
        override suspend fun prepara(v: Voce, respiro: suspend () -> Unit, avanza: (Long) -> Unit): Voce {
            if (rotta) throw IOException("rete")
            avanza(4); pronta = true
            return v.copy(nome = "video.webm", dimensione = 4)
        }
        override fun leggi(percorso: String) = "dati".byteInputStream()
    }

    @Test fun preparaCambiaNome() = runBlocking {
        val a = t.newFolder("a")
        java.io.File(a, "video.webm").writeText("vecchio")
        val e = Motore(Richiesta(Azione.COPIA, scaricante(), listOf("v"), FonteLocale, a.path, Conflitto.TIENI_ENTRAMBI), {}) {}.esegui()
        assertTrue(e.errori.isEmpty())
        assertEquals("vecchio", java.io.File(a, "video.webm").readText())
        assertEquals("dati", java.io.File(a, "video (1).webm").readText())
    }

    @Test fun preparaFallita() = runBlocking {
        val a = t.newFolder("b")
        val e = Motore(Richiesta(Azione.COPIA, scaricante(true), listOf("v"), FonteLocale, a.path), {}) {}.esegui()
        assertEquals(1, e.errori.size); assertEquals(0, a.list()!!.size)
    }
}
