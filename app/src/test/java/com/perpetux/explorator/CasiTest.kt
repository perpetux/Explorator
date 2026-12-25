package com.perpetux.explorator

import com.perpetux.explorator.locale.*
import com.perpetux.explorator.nucleo.*
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.text.Normalizer

/** Nomi difficili, voci annidate, motivi degli errori. */
class CasiTest {
    @get:Rule val t = TemporaryFolder()
    private lateinit var da: File
    private lateinit var a: File
    @Before fun p() { da = t.newFolder("da"); a = t.newFolder("a"); Cestino.radici = listOf(t.root.path) }
    private fun File.file(n: String, s: String = "x") = File(this, n).apply { parentFile!!.mkdirs(); writeText(s) }
    private suspend fun fai(z: Azione, vararg f: File, c: Conflitto = Conflitto.TIENI_ENTRAMBI, dove: File = a, o: Fonte = FonteLocale) =
        Motore(Richiesta(z, o, f.map { it.path }, o, dove.path, c), {}) {}.esegui()
    private fun albero(r: File) = r.walk().filter { it != r }.map { it.relativeTo(r).path + if (it.isDirectory) "/" else "" }.sorted().toList()

    // ricerca, seleziona tutto: cartella + cio che contiene
    @Test fun annidatiSposta() = runTest {
        da.file("foto/foto1.jpg"); da.file("foto/foto2/x.txt")
        val e = fai(Azione.SPOSTA, File(da, "foto"), File(da, "foto/foto1.jpg"), File(da, "foto/foto2"))
        assertEquals(listOf("foto/", "foto/foto1.jpg", "foto/foto2/", "foto/foto2/x.txt"), albero(a)); assertTrue(e.errori.isEmpty())
    }
    @Test fun annidatiSpostaOrdineInverso() = runTest {
        da.file("foto/foto1.jpg"); da.file("foto/z.txt")
        fai(Azione.SPOSTA, File(da, "foto/foto1.jpg"), File(da, "foto"))
        assertTrue(File(a, "foto/foto1.jpg").exists())
    }
    @Test fun annidatiCestina() = runTest {
        da.file("foto/foto1.jpg")
        val e = fai(Azione.CESTINA, File(da, "foto"), File(da, "foto/foto1.jpg"))
        assertTrue(e.errori.isEmpty())
    }
    @Test fun annidatiCopia() = runTest {
        da.file("foto/foto1.jpg")
        fai(Azione.COPIA, File(da, "foto"), File(da, "foto/foto1.jpg"))
        assertFalse(File(a, "foto1.jpg").exists())
    }
    // Salta quando i tipi sono diversi
    @Test fun saltaFileSuCartella() = runTest {
        val f = da.file("doc"); File(a, "doc").mkdir()
        fai(Azione.SPOSTA, f, c = Conflitto.SALTA)
        assertEquals(listOf("doc/"), albero(a)); assertTrue(f.exists())
    }
    @Test fun saltaCartellaSuFile() = runTest {
        da.file("doc/x"); a.file("doc")
        fai(Azione.SPOSTA, File(da, "doc"), c = Conflitto.SALTA)
        assertEquals(listOf("doc"), albero(a))
    }
    // nomi lunghi
    private val lungo = "à".repeat(125) + "b.txt"
    @Test fun lungoCopiaSemplice() = runTest {
        assertEquals(255, lungo.toByteArray().size)
        assertTrue(fai(Azione.COPIA, da.file(lungo)).errori.isEmpty())
    }
    @Test fun lungoDoppione() = runTest {
        val f = da.file(lungo, "y".repeat(3_000_000)); a.file(lungo)
        var scritti = 0L
        val e = Motore(Richiesta(Azione.COPIA, FonteLocale, listOf(f.path), FonteLocale, a.path), {}) { scritti = maxOf(scritti, it.fatti) }.esegui()
        assertTrue(e.errori.isEmpty())
    }
    @Test fun lungoRipristina() {
        val f = da.file(lungo); val id = Cestino.butta(f.path); da.file(lungo, "altro")
        val r = runCatching { Cestino.ripristina(id) }; assertTrue(r.isSuccess)
    }
    // motivi
    @Test fun motivi() {
        val m = listOf("Read-only file system", "No such file or directory", "File name too long", "Invalid argument", "write failed: EROFS (Read-only file system)", "open failed: EINVAL (Invalid argument)")
            .associateWith { motivo(IOException(it)) }
        assertFalse(m.values.any { it == Motivo.ALTRO })
    }
    @Test fun cartellaVietata() = runTest {
        val x = File(da, "x").apply { mkdir() }; x.file("s"); x.setReadable(false)
        val e = try { fai(Azione.COPIA, x) } finally { x.setReadable(true) }
        assertEquals(Motivo.NEGATO, e.errori.single().motivo)
    }
    @Test fun arrivoSparito() = runTest {
        val f = da.file("s"); a.delete(); val e = fai(Azione.COPIA, f)
        assertEquals(Motivo.SPARITO, e.errori.single().motivo)
    }
    // cestino di un altro volume dentro una cartella (copia della SD fatta dal PC)
    @Test fun cestinoAnnidatoCopia() = runTest {
        da.file("copiaSD/.explorator-cestino/1-0/file/importante.txt"); da.file("copiaSD/a.txt")
        val e = fai(Azione.COPIA, File(da, "copiaSD")); 
        assertTrue(File(a, "copiaSD/.explorator-cestino").exists() || e.errori.isNotEmpty())
    }
    @Test fun cestinoAnnidatoElimina() = runTest {
        da.file("copiaSD/.explorator-cestino/1-0/file/importante.txt")
        val e = fai(Azione.ELIMINA, File(da, "copiaSD")); assertTrue(e.errori.isEmpty())
    }
    @Test fun svuotaDueVolte() = runTest {
        val id = File(Cestino.butta(da.file("s").path)); fai(Azione.ELIMINA, id); val e = fai(Azione.ELIMINA, id)
        assertTrue(e.errori.isEmpty())
    }
    // nomi dei doppioni
    @Test fun doppioneDiDoppione() = runTest {
        val f = da.file("a (1).txt"); fai(Azione.COPIA, f, dove = da); val g = da.file("b.tar.gz"); fai(Azione.COPIA, g, dove = da)
        val h = da.file("Sig. Rossi"); fai(Azione.COPIA, h, dove = da)
        assertTrue(File(da, "a (1) (1).txt").exists()); assertTrue(File(da, "b (1).tar.gz").exists()); assertTrue(File(da, "Sig. Rossi (1)").exists())
    }
    // casi che devono andare
    @Test fun nomiStrani() = runTest {
        val n = listOf("🎄 festa.jpg", "Caffè.txt", Normalizer.normalize("Caffè.txt", Normalizer.Form.NFD), ".nascosto", "senza", "a.tar.gz", "fine ", "x:y?.txt", "file.", "zero")
        n.forEach { da.file("d/$it", if (it == "zero") "" else "c") }; File(da, "d/vuota").mkdir()
        val prima = albero(File(da, "d"))
        assertTrue(fai(Azione.COPIA, File(da, "d")).errori.isEmpty()); assertEquals(prima, albero(File(a, "d")))
        val c = fai(Azione.CESTINA, *File(da, "d").listFiles()!!); assertTrue(c.errori.isEmpty()); assertEquals(0, albero(File(da, "d")).size)
        c.cestinati.forEach { Cestino.ripristina(it) }; assertEquals(prima, albero(File(da, "d")))
        File(da, "d/zero").renameTo(File(da, "d/zero")); FonteLocale.rinomina(File(da, "d/🎄 festa.jpg").path, "🎅🏽.jpg"); assertTrue(File(da, "d/🎅🏽.jpg").exists())
    }
    @Test fun profonda() = runTest {
        var d = File(da, "p").apply { mkdir() }; repeat(300) { d = File(d, "a"); if (!d.mkdir()) error("$it") }
        File(d, "f").writeText("1")
        var err: Throwable? = null
        val th = Thread(null, { try { kotlinx.coroutines.runBlocking { assertTrue(fai(Azione.COPIA, File(da, "p")).errori.isEmpty()); assertTrue(fai(Azione.ELIMINA, File(da, "p")).errori.isEmpty()) } } catch (x: Throwable) { err = x } }, "x", 1_000_000)
        th.start(); th.join(); assertNull(err); assertFalse(File(da, "p").exists())
    }
}
