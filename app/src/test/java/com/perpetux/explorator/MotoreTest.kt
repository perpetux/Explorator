package com.perpetux.explorator

import com.perpetux.explorator.locale.Cestino
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class MotoreTest {
    @get:Rule val t = TemporaryFolder()
    private lateinit var da: File
    private lateinit var a: File

    @Before fun prepara() { da = t.newFolder("da"); a = t.newFolder("a") }

    private fun File.file(nome: String, testo: String) = File(this, nome).apply { parentFile!!.mkdirs(); writeText(testo) }

    private suspend fun fai(
        azione: Azione, vararg f: File, c: Conflitto = Conflitto.TIENI_ENTRAMBI, dove: File = a,
        origine: Fonte = FonteLocale, respiro: suspend () -> Unit = {},
    ) = Motore(Richiesta(azione, origine, f.map { it.path }, FonteLocale, dove.path, c), respiro) {}.esegui()

    @Test fun copiaCartella() = runTest {
        da.file("x/uno.txt", "1"); da.file("x/y/due.txt", "22"); File(da, "x/vuota").mkdirs()
        val e = fai(Azione.COPIA, File(da, "x"))
        assertTrue(e.errori.isEmpty())
        assertEquals("22", File(a, "x/y/due.txt").readText())
        assertTrue(File(a, "x/vuota").isDirectory)
        assertTrue(File(da, "x/uno.txt").exists())
    }

    @Test fun conservaLaData() = runTest {
        val f = da.file("d.txt", "d"); f.setLastModified(1_600_000_000_000)
        fai(Azione.COPIA, f)
        assertEquals(1_600_000_000_000, File(a, "d.txt").lastModified())
    }

    @Test fun tieneEntrambi() = runTest {
        val f = da.file("d.tar.gz", "nuovo"); a.file("d.tar.gz", "vecchio")
        fai(Azione.COPIA, f)
        assertEquals("vecchio", File(a, "d.tar.gz").readText())
        assertEquals("nuovo", File(a, "d (1).tar.gz").readText())
    }

    @Test fun sostituisce() = runTest {
        val f = da.file("d.txt", "nuovo"); a.file("d.txt", "vecchio")
        fai(Azione.SPOSTA, f, c = Conflitto.SOSTITUISCI)
        assertEquals("nuovo", File(a, "d.txt").readText())
        assertFalse(f.exists())
    }

    @Test fun saltaETieneLOriginale() = runTest {
        da.file("x/uno.txt", "nuovo"); da.file("x/due.txt", "2"); a.file("x/uno.txt", "vecchio")
        fai(Azione.SPOSTA, File(da, "x"), c = Conflitto.SALTA)
        assertEquals("vecchio", File(a, "x/uno.txt").readText())
        assertEquals("nuovo", File(da, "x/uno.txt").readText())
        assertTrue(File(a, "x/due.txt").exists())
        assertFalse(File(da, "x/due.txt").exists())
    }

    @Test fun copiaSuSeStesso() = runTest {
        val f = da.file("d.txt", "d")
        fai(Azione.COPIA, f, c = Conflitto.SOSTITUISCI, dove = da)
        assertEquals("d", f.readText()); assertEquals("d", File(da, "d (1).txt").readText())
    }

    @Test fun spostaDoveSiTrovaGia() = runTest {
        val f = da.file("d.txt", "d")
        fai(Azione.SPOSTA, f, c = Conflitto.SOSTITUISCI, dove = da)
        assertEquals(listOf("d.txt"), da.list()!!.toList())
    }

    @Test fun cartellaDentroSeStessa() = runTest {
        da.file("x/y/uno.txt", "1")
        for (z in listOf(Azione.COPIA, Azione.SPOSTA)) {
            val e = fai(z, File(da, "x"), dove = File(da, "x/y"))
            assertEquals(1, e.errori.size)
            assertEquals(listOf("uno.txt"), File(da, "x/y").list()!!.toList())
        }
    }

    @Test fun nomeSimileNonEDentro() = runTest {
        da.file("x/uno.txt", "1"); val x2 = File(da, "x2").apply { mkdirs() }
        assertTrue(fai(Azione.SPOSTA, File(da, "x"), dove = x2).errori.isEmpty())
        assertTrue(File(x2, "x/uno.txt").exists())
    }

    @Test fun annullaNonLasciaTracce() = runTest {
        val f = da.file("g.bin", "x".repeat(2_000_000)); a.file("g.bin", "vecchio")
        var n = 0
        try {
            fai(Azione.SPOSTA, f, c = Conflitto.SOSTITUISCI) { if (++n > 5) throw InterruptedException() }
            fail()
        } catch (_: InterruptedException) {}
        assertEquals("vecchio", File(a, "g.bin").readText())
        assertEquals(1, a.list()!!.size)
        assertEquals(2_000_000, f.length())
    }

    @Test fun letturaInterrottaNonEliminaLOriginale() = runTest {
        val f = da.file("g.txt", "contenuto")
        val rotta = object : Fonte by FonteLocale {
            override fun leggi(percorso: String): InputStream = "cont".byteInputStream()
        }
        val e = fai(Azione.SPOSTA, f, origine = rotta)
        assertEquals(1, e.errori.size)
        assertTrue(f.exists()); assertEquals(0, a.list()!!.size)
    }

    @Test fun unErroreNonFermaGliAltri() = runTest {
        val f = da.file("ok.txt", "ok")
        val e = fai(Azione.COPIA, File(da, "manca"), f)
        assertEquals(1, e.errori.size); assertTrue(File(a, "ok.txt").exists())
    }

    @Test fun elimina() = runTest {
        da.file("x/y/uno.txt", "1")
        fai(Azione.ELIMINA, File(da, "x"))
        assertEquals(0, da.list()!!.size)
    }

    @Test fun rinominaNonSovrascrive() {
        val f = da.file("a.txt", "a"); da.file("b.txt", "b")
        assertThrows(IOException::class.java) { FonteLocale.rinomina(f.path, "b.txt") }
        assertThrows(IOException::class.java) { FonteLocale.rinomina(f.path, "../c.txt") }
        assertEquals("b", File(da, "b.txt").readText())
        FonteLocale.rinomina(f.path, "A.txt")
        assertTrue(File(da, "A.txt").exists())
    }

    @Test fun cestinoERipristino() = runTest {
        Cestino.radici = listOf(t.root.path)
        val f = da.file("x/y/uno.txt", "1"); val x = File(da, "x")
        val e = fai(Azione.CESTINA, x)
        assertTrue(e.errori.isEmpty()); assertFalse(x.exists())
        assertEquals(listOf(x.path), Cestino.elenca().map { it.origine })
        // Il cestino non si vede sfogliando il volume.
        assertTrue(FonteLocale.elenca(t.root.path).none { it.nome == Cestino.NOME })
        assertEquals(x.path, Cestino.ripristina(e.cestinati.single()))
        assertEquals("1", f.readText()); assertTrue(Cestino.elenca().isEmpty())
        assertEquals(listOf(".nomedia"), File(t.root, Cestino.NOME).list()!!.toList())
    }

    @Test fun ripristinoNonSovrascriveERicreaLaCartella() = runTest {
        Cestino.radici = listOf(t.root.path)
        val f = da.file("z/d.txt", "vecchio")
        val a1 = fai(Azione.CESTINA, f).cestinati.single()
        f.writeText("nuovo")
        assertEquals(File(da, "z/d (1).txt").path, Cestino.ripristina(a1))
        assertEquals("nuovo", f.readText())
        val a2 = fai(Azione.CESTINA, f).cestinati.single()
        File(da, "z").deleteRecursively()
        Cestino.ripristina(a2)
        assertEquals("nuovo", f.readText())
    }

    @Test fun stessoNomeDueVolteNelCestino() = runTest {
        Cestino.radici = listOf(t.root.path)
        val f = da.file("d.txt", "1"); val e1 = fai(Azione.CESTINA, f)
        da.file("d.txt", "2"); val e2 = fai(Azione.CESTINA, f)
        assertEquals(2, Cestino.elenca().size)
        Cestino.ripristina(e1.cestinati.single()); assertEquals("1", f.readText())
        Cestino.ripristina(e2.cestinati.single()); assertEquals("2", File(da, "d (1).txt").readText())
    }

    @Test fun senzaCestinoNonElimina() = runTest {
        Cestino.radici = emptyList()
        val f = da.file("d.txt", "1")
        assertEquals(1, fai(Azione.CESTINA, f).errori.size); assertTrue(f.exists())
    }

    @Test fun origineFuoriDalVolumeRestaDentro() = runTest {
        Cestino.radici = listOf(da.path)
        val id = fai(Azione.CESTINA, da.file("d.txt", "1")).cestinati.single()
        File(id, "origine").writeText(da.path + "/../fuori.txt")
        assertEquals(File(da, "d.txt").path, Cestino.ripristina(id))
    }

    private fun piccola(liberi: Long) = object : Fonte by FonteLocale { override fun spazio(cartella: String) = liberi }

    @Test fun spazioInsufficienteNonCopiaNiente() = runTest {
        da.file("x/uno.txt", "12345"); da.file("x/due.txt", "12345")
        val r = Richiesta(Azione.COPIA, FonteLocale, listOf(File(da, "x").path), piccola(8), a.path)
        val e = Motore(r, {}) {}.esegui()
        assertEquals(2L, e.mancano); assertEquals(Motivo.SPAZIO, e.errori.single().motivo); assertEquals(0, a.list()!!.size)
        // Ciò che si salta non occupa spazio.
        a.file("x/uno.txt", "vecchio")
        assertEquals(0L, Motore(r.copy(conflitto = Conflitto.SALTA), {}) {}.esegui().mancano)
        assertTrue(File(a, "x/due.txt").exists())
    }

    @Test fun riprovaSoloINonRiusciti() = runTest {
        da.file("x/y/uno.txt", "1"); da.file("x/due.txt", "2")
        val rotta = object : Fonte by FonteLocale {
            override fun leggi(percorso: String) = if (percorso.endsWith("uno.txt")) throw IOException() else FonteLocale.leggi(percorso)
        }
        for (z in listOf(Azione.COPIA, Azione.SPOSTA)) {
            val r = Richiesta(z, rotta, listOf(File(da, "x").path), FonteLocale, a.path)
            val e = Motore(r, {}) {}.esegui()
            assertEquals(1, e.errori.size)
            for (n in r.copy(origine = FonteLocale).riprova(e.errori)) assertTrue(Motore(n, {}) {}.esegui().errori.isEmpty())
            assertEquals("1", File(a, "x/y/uno.txt").readText())
            assertEquals(listOf("due.txt", "y"), File(a, "x").list()!!.sorted())
            assertEquals(z == Azione.COPIA, File(da, "x").exists())
            a.deleteRecursively(); a.mkdirs()
        }
    }
}
