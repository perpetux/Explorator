package com.perpetux.explorator

import com.perpetux.explorator.link.Brano
import com.perpetux.explorator.link.Come
import com.perpetux.explorator.link.DaScaricare
import com.perpetux.explorator.link.Esecutore
import com.perpetux.explorator.link.FonteLink
import com.perpetux.explorator.link.Registro
import com.perpetux.explorator.link.Ripresa
import com.perpetux.explorator.link.riprendi
import com.perpetux.explorator.link.scaricaFile
import com.perpetux.explorator.link.scaricati
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Esito
import com.perpetux.explorator.nucleo.Motore
import com.perpetux.explorator.nucleo.Richiesta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random

/** L'app chiusa a metà di uno scaricamento: la cartella copiata in quel momento è ciò che trova chi la riapre. */
class RipresaTest {
    @get:Rule val t = TemporaryFolder()
    @Volatile private var dati = Random(3).nextBytes(12 * 1024 * 1024 + 5)
    @Volatile private var versione = "uno"
    private val mandati = AtomicLong()
    private val chiesti = Collections.synchronizedList(mutableListOf<String>())
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val qui get() = "http://127.0.0.1:${server.localPort}"
    private val motori = object : Esecutore {
        override suspend fun esegui(vararg argomenti: String, riga: (JSONObject) -> Unit): JSONObject = throw IllegalStateException()
        override suspend fun aggiornaPerErrore() = false
    }

    @Before fun accendi() { thread(isDaemon = true) { runCatching { while (true) server.accept().let { s -> thread(isDaemon = true) { runCatching { s.use(::rispondi) } } } } } }
    @After fun spegni() = server.close()

    private fun rispondi(s: Socket) {
        val righe = s.getInputStream().bufferedReader().let { i -> generateSequence { i.readLine()?.ifEmpty { null } }.toList() }
        val percorso = righe[0].split(' ')[1]
        chiesti += percorso
        val corpo = if (percorso == "/grande") dati else percorso.toByteArray()
        val r = righe.firstNotNullOf { Regex("Range: bytes=(\\d+)-(\\d*)", RegexOption.IGNORE_CASE).matchEntire(it) }.groupValues
        val da = r[1].toInt()
        val a = r[2].toIntOrNull() ?: (corpo.size - 1)
        val o = s.getOutputStream()
        o.write("HTTP/1.1 206 Parte\r\nETag: $versione\r\nContent-Length: ${a - da + 1}\r\nContent-Range: bytes $da-$a/${corpo.size}\r\nConnection: close\r\n\r\n".toByteArray())
        // La prima domanda, su tutto il file, serve solo alle dimensioni.
        if (r[2].isNotEmpty()) for (i in da..a step 64 * 1024) { val n = minOf(64 * 1024, a - i + 1); o.write(corpo, i, n); mandati.addAndGet(n.toLong()) }
    }

    private fun voce(n: String) = DaScaricare(n, -1, Come.Diretto("$qui/$n"))

    private fun fai(r: Richiesta, avanza: (Long) -> Unit = {}): Esito = runBlocking { Motore(r, {}) { avanza(it.fatti) }.esegui() }

    /** Comincia, e copia il registro quando [quando] è vero: come se l'app fosse stata chiusa lì. */
    private fun chiudiA(voci: List<DaScaricare>, dentro: String?, dove: File, copia: File, quando: (File) -> Boolean) = runBlocking {
        val g = Registro(t.newFolder())
        val f = FonteLink(voci, dentro, g, motori)
        f.registra(f.radici, dove.path, Conflitto.TIENI_ENTRAMBI)
        val r = Richiesta(com.perpetux.explorator.nucleo.Azione.COPIA, f, f.radici, com.perpetux.explorator.locale.FonteLocale, dove.path)
        try {
            Motore(r, { if (quando(g.cartella)) { g.cartella.copyRecursively(copia, true); throw CancellationException() } }) {}.esegui()
        } catch (_: CancellationException) {}
    }

    @Test fun elencoRipresoSenzaDoppioni() {
        val dove = t.newFolder("arrivo"); val copia = t.newFolder("copia")
        chiudiA(listOf("a", "b", "c").map(::voce), "Raccolta", dove, copia) { File(dove, "Raccolta/b").exists() }
        assertEquals(listOf("a", "b"), File(dove, "Raccolta").list()!!.sorted())
        chiesti.clear()
        val r = riprendi(Registro(copia), motori) { throw AssertionError() }!!
        assertTrue(fai(r).errori.isEmpty())
        assertEquals(listOf("a", "b", "c"), File(dove, "Raccolta").list()!!.sorted())
        assertEquals("/c", File(dove, "Raccolta/c").readText())
        assertEquals(setOf("/c"), chiesti.toSet())
        (r.origine as FonteLink).chiudi()
        assertFalse(copia.exists())
    }

    @Test fun fileGrandeRipresoDaDoveEra() {
        val dove = t.newFolder("arrivo"); val copia = t.newFolder("copia")
        // Tutte le parti hanno già scritto qualcosa sul disco e l'annotazione esiste.
        chiudiA(listOf(voce("grande")), null, dove, copia) { c -> File(c, "0").isDirectory && scaricati(File(c, "0")).let { it > 3_000_000 && File(c, "0/video.stato").exists() } }
        val presi = scaricati(File(copia, "0"))
        assertTrue("$presi", presi > 0)
        mandati.set(0)
        var primo = -1L
        assertTrue(fai(riprendi(Registro(copia), motori) {}!!) { if (primo <= 0) primo = it }.errori.isEmpty())
        assertArrayEquals(dati, File(dove, "grande").readBytes())
        assertEquals(presi, primo)
        assertEquals(dati.size - presi, mandati.get())
    }

    @Test fun fileCambiatoSulSito() = runBlocking {
        val f = File(t.newFolder(), "f")
        var presi = 0L
        try { scaricaFile("$qui/grande", emptyMap(), f, { if (presi > 3_000_000) throw CancellationException() }) { presi = it } } catch (_: CancellationException) {}
        // Un'annotazione che dice metà file, come dopo una chiusura.
        val passo = dati.size / 4L
        File(f.path + ".stato").writeText("${dati.size}\n${(0 until 4).joinToString(" ") { "${it * passo + 10}" }}\nuno")
        dati = Random(9).nextBytes(dati.size); versione = "due"
        scaricaFile("$qui/grande", emptyMap(), f, {}) {}
        assertArrayEquals(dati, f.readBytes())
    }

    @Test fun prontoNonSiRiscarica() {
        val dove = t.newFolder("arrivo"); val copia = t.newFolder("copia")
        chiudiA(listOf(voce("a")), null, dove, copia) { File(it, "0/pronto").exists() }
        assertFalse(File(dove, "a").exists())
        chiesti.clear()
        assertTrue(fai(riprendi(Registro(copia), motori) {}!!).errori.isEmpty())
        assertEquals("/a", File(dove, "a").readText())
        assertTrue(chiesti.isEmpty())
    }

    @Test fun annotazioniIntere() {
        val g = Registro(File(t.root, "g"))
        val voci = listOf(
            DaScaricare("è \"x\".mp4", 12, Come.Diretto("https://e.com/v", mapOf("Referer" to "https://e.com"), "https://e.com/a", mapOf("X" to "1"), "mp4")),
            DaScaricare("y.mp3", -1, Come.Ytdlp("https://e.com/y", "137+140", "mp4", "mp4", 720, true), Brano("T", "A", "Al", 3, "https://e.com/c")),
            DaScaricare("z", -1, Come.Ytdlp("https://e.com/z"), Brano("Z")),
        )
        g.scrivi(Ripresa(voci, "D", listOf("D"), "/x", Conflitto.SALTA, setOf(1)))
        g.fatto(2)
        File(g.cartella, "fatti").appendText("1")
        val r = g.leggi()!!
        assertEquals(voci, r.voci); assertEquals("D", r.dentro); assertEquals(listOf("D"), r.percorsi)
        assertEquals("/x", r.cartella); assertEquals(Conflitto.SALTA, r.conflitto); assertEquals(setOf(1, 2), r.fatti)
    }

    @Test fun rovinatoOFinitoSiToglie() {
        val rotto = Registro(t.newFolder()); File(rotto.cartella, "lavoro.json").writeText("{\"voci\":")
        assertNull(riprendi(rotto, motori) {}); assertFalse(rotto.cartella.exists())
        val finito = Registro(t.newFolder()).apply { scrivi(Ripresa(listOf(voce("a")), null, listOf("a"), t.root.path, Conflitto.SALTA, setOf(0))) }
        assertNull(riprendi(finito, motori) {}); assertFalse(finito.cartella.exists())
    }

    @Test fun cartellaCheManca() {
        val via = File(t.root, "scheda")
        val g = Registro(t.newFolder()).apply { scrivi(Ripresa(listOf(voce("a")), null, listOf("a"), via.path, Conflitto.SALTA, emptySet())) }
        assertNull(riprendi(g, motori) {}); assertTrue(g.cartella.exists())
        via.mkdirs()
        assertNotNull(riprendi(g, motori) {})
    }

    @Test fun nonInsisteSeLAppSiChiudeSempre() {
        val g = Registro(t.newFolder()).apply { scrivi(Ripresa(listOf(voce("a"), voce("b")), null, listOf("a", "b"), t.root.path, Conflitto.SALTA, emptySet())) }
        var arreso = 0
        repeat(3) { assertNotNull(riprendi(g, motori) { arreso++ }) }
        // Andato avanti: si ricomincia a contare.
        g.fatto(0)
        repeat(3) { assertNotNull(riprendi(g, motori) { arreso++ }) }
        assertEquals(0, arreso)
        assertNull(riprendi(g, motori) { arreso++ })
        assertEquals(1, arreso); assertFalse(g.cartella.exists())
    }
}
