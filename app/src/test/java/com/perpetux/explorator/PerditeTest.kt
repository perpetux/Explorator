package com.perpetux.explorator
import com.perpetux.explorator.locale.*
import com.perpetux.explorator.nucleo.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.*
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.*

/** Situazioni in cui un file potrebbe sparire senza errori. */
class PerditeTest {
    @get:Rule val t = TemporaryFolder()
    lateinit var da: File; lateinit var a: File
    @Before fun p() { da = t.newFolder("da"); a = t.newFolder("a") }
    fun File.file(n: String, s: String) = File(this, n).apply { parentFile!!.mkdirs(); writeText(s) }
    suspend fun fai(z: Azione, vararg f: String, c: Conflitto = Conflitto.TIENI_ENTRAMBI, dove: File = a, o: Fonte = FonteLocale, d: Fonte = o) =
        Motore(Richiesta(z, o, f.toList(), d, dove.path, c), {}) {}.esegui()
    fun tutti(r: File) = r.walk().filter { it.isFile }.map { it.relativeTo(t.root).path + "=" + it.readText().take(20) }.sorted().toList()

    // Simula la memoria Android: "da/foto" e "da/Foto" sono la stessa cartella.
    fun giu(p: String) = p.replace("/Foto", "/foto")
    val insensibile = object : Fonte by FonteLocale {
        override fun elenca(cartella: String) = FonteLocale.elenca(giu(cartella)).map { it.copy(percorso = cartella + "/" + it.nome) }
        override fun voce(percorso: String) = FonteLocale.voce(giu(percorso))?.copy(percorso = percorso)
        override fun stesso(a: String, b: String) = FonteLocale.stesso(giu(a), giu(b))
        override fun leggi(percorso: String) = FonteLocale.leggi(giu(percorso))
        override fun scrivi(cartella: String, nome: String, sostituisci: Boolean) = FonteLocale.scrivi(giu(cartella), nome, sostituisci)
        override fun creaCartella(cartella: String, nome: String) = cartella + "/" + File(FonteLocale.creaCartella(giu(cartella), nome)).name
        override fun elimina(percorso: String) = FonteLocale.elimina(giu(percorso))
        override fun spostaDiretto(percorso: String, cartella: String, nome: String) = FonteLocale.spostaDiretto(giu(percorso), giu(cartella), nome)
    }

    @Test fun aliasMaiuscolePerdeIlFile() = runTest {
        da.file("foto/a.jpg", "unica")
        val e = fai(Azione.SPOSTA, "$da/foto/a.jpg", c = Conflitto.SOSTITUISCI, dove = File(da, "Foto"), o = insensibile)
        assertEquals("errori=${e.errori}", listOf("da/foto/a.jpg=unica"), tutti(t.root))
    }
    @Test fun aliasMaiuscoleDentroSeStessa() = runTest {
        da.file("foto/a.jpg", "unica"); File(da, "foto/sub").mkdirs()
        val e = fai(Azione.COPIA, "$da/foto", dove = File(da, "Foto/sub"), o = insensibile)
        assertTrue("file=${tutti(t.root).size} lungo=${t.root.walk().maxOf { it.path.length }} err=${e.errori.map{it.motivo}}", tutti(t.root).size <= 2)
    }
    @Test fun omonimiConSostituisci() = runTest {
        da.file("1/cover.jpg", "uno"); da.file("2/cover.jpg", "due"); da.file("3/cover.jpg", "tre"); a.file("cover.jpg", "vecchia")
        val e = fai(Azione.SPOSTA, "$da/1/cover.jpg", "$da/2/cover.jpg", "$da/3/cover.jpg", c = Conflitto.SOSTITUISCI)
        val r = tutti(t.root).map { it.substringAfter("=") }
        assertTrue("errori=${e.errori.size} rimasti=${tutti(t.root)}", r.containsAll(listOf("uno", "due", "tre")))
    }
    @Test fun parzialeOrfanoBloccaElimina() = runTest {
        da.file("x/a.txt", "1"); da.file("x/.copia123${FonteLocale.PARZIALE}", "resto")
        val e = fai(Azione.ELIMINA, "$da/x")
        assertTrue("errori=${e.errori.map{it.motivo}} restano=${tutti(t.root)}", e.errori.isEmpty())
    }
    @Test fun parzialeOrfanoBloccaCestino() = runTest {
        Cestino.radici = listOf(t.root.path)
        da.file("x/a.txt", "1"); da.file("x/.copia123${FonteLocale.PARZIALE}", "resto")
        val id = fai(Azione.CESTINA, "$da/x").cestinati.single()
        val e = fai(Azione.ELIMINA, id)
        assertTrue("errori=${e.errori.map{it.motivo}} cestino=${Cestino.elenca().map { it.origine }}", Cestino.elenca().isEmpty())
    }
    @Test fun modificatoDuranteLaConferma() = runTest {
        val f = da.file("v.mp4", "inizio")
        val lenta = object : Fonte by FonteLocale {
            override fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura {
                val s = FonteLocale.scrivi(cartella, nome, sostituisci)
                return object : Scrittura by s { override fun conferma(data: Long): String { f.appendText("+fine"); return s.conferma(data) } }
            }
        }
        fai(Azione.SPOSTA, f.path, d = lenta)
        assertTrue(tutti(t.root).toString(), tutti(t.root).any { it.endsWith("inizio+fine") })
    }
    @Test fun sostituzioneNonAtomica() = runTest {
        val f = da.file("d.txt", "nuovo"); a.file("d.txt", "vecchio")
        val w = FileSystems.getDefault().newWatchService()
        a.toPath().register(w, StandardWatchEventKinds.ENTRY_DELETE)
        fai(Azione.COPIA, f.path, c = Conflitto.SOSTITUISCI)
        Thread.sleep(300)
        val ev = w.poll(3, java.util.concurrent.TimeUnit.SECONDS)?.pollEvents().orEmpty().map { it.context().toString() }
        assertFalse("cancellati=$ev", "d.txt" in ev)
    }
    @Test fun controlloAtomica() {
        val n = a.file("n", "nuovo"); val v = a.file("d.txt", "vecchio")
        val w = FileSystems.getDefault().newWatchService()
        a.toPath().register(w, StandardWatchEventKinds.ENTRY_DELETE)
        Files.move(n.toPath(), v.toPath(), StandardCopyOption.ATOMIC_MOVE)
        Thread.sleep(300)
        val ev = w.poll(3, java.util.concurrent.TimeUnit.SECONDS)?.pollEvents().orEmpty().map { it.context().toString() }
        assertEquals("nuovo", v.readText()); assertFalse("cancellati=$ev", "d.txt" in ev)
    }
    // Il primo si sposta direttamente, il secondo non deve sostituirlo.
    @Test fun omonimiSpostatiDirettamente() = runTest {
        da.file("1/a.jpg", "uno"); da.file("2/a.jpg", "due"); da.file("1/b.jpg", "tre"); a.file("b.jpg", "vecchia")
        fai(Azione.SPOSTA, "$da/1/a.jpg", "$da/2/a.jpg", "$da/1/b.jpg", c = Conflitto.SOSTITUISCI)
        assertEquals(setOf("uno", "due", "tre"), tutti(t.root).map { it.substringAfter("=") }.toSet())
    }
    @Test fun omonimiDentroCartelle() = runTest {
        da.file("1/x/f.txt", "uno"); da.file("2/x/f.txt", "due"); da.file("1/b.txt", "tre"); a.file("b.txt", "vecchio")
        fai(Azione.SPOSTA, "$da/1/x", "$da/2/x", "$da/1/b.txt", c = Conflitto.SOSTITUISCI)
        assertEquals(setOf("uno", "due", "tre"), tutti(t.root).map { it.substringAfter("=") }.toSet())
    }
    @Test fun nonSostituisceUnaVoceSceltaGiaADestinazione() = runTest {
        da.file("1/a.jpg", "uno"); a.file("a.jpg", "due")
        for (z in listOf(Azione.COPIA, Azione.SPOSTA)) {
            fai(z, "$da/1/a.jpg", "$a/a.jpg", c = Conflitto.SOSTITUISCI)
            assertTrue(tutti(t.root).toString(), tutti(t.root).map { it.substringAfter("=") }.containsAll(listOf("uno", "due")))
        }
    }
    @Test fun sostituisceAncoraIVecchi() = runTest {
        da.file("x/f.txt", "nuovo"); a.file("x/f.txt", "vecchio")
        assertTrue(fai(Azione.SPOSTA, "$da/x", c = Conflitto.SOSTITUISCI).errori.isEmpty())
        assertEquals(listOf("a/x/f.txt=nuovo"), tutti(t.root))
    }
    @Test fun dimensioneIgnotaNonEliminaLOriginale() = runTest {
        val f = da.file("d.txt", "contenuto")
        val ignota = object : Fonte by FonteLocale {
            override fun voce(percorso: String) = FonteLocale.voce(percorso)?.copy(dimensione = -1)
            override fun leggi(percorso: String) = "cont".byteInputStream()
        }
        val e = fai(Azione.SPOSTA, f.path, o = ignota, d = FonteLocale)
        assertEquals(1, e.errori.size); assertEquals("contenuto", f.readText())
    }
    @Test fun copieInterrottePulite() {
        FonteLocale.registro = File(t.root, "registro")
        try {
            FonteLocale.scrivi(a.path, "g.bin", false).flusso.use { it.write(1) }   // processo morto qui
            val mio = a.file("mio.txt", "resta")
            FonteLocale.pulisci(FonteLocale.interrotte())
            assertEquals(listOf("mio.txt"), a.list()!!.toList()); assertEquals("resta", mio.readText())
            assertTrue(FonteLocale.interrotte().isEmpty())
            val s = FonteLocale.scrivi(a.path, "ok.bin", false); s.conferma(0)
            assertTrue(FonteLocale.interrotte().isEmpty()); assertTrue(File(a, "ok.bin").exists())
        } finally { FonteLocale.registro = null }
    }
    @Test fun cartellaConAltroNonSiElimina() {
        da.file("x/.copia1${FonteLocale.PARZIALE}", "resto"); da.file("x/mio.txt", "mio")
        assertThrows(DirectoryNotEmptyException::class.java) { FonteLocale.elimina("$da/x") }
        assertEquals(2, File(da, "x").list()!!.size)
    }
}
