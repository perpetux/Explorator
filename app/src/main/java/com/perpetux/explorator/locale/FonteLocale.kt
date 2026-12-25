package com.perpetux.explorator.locale

import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Scrittura
import com.perpetux.explorator.nucleo.Voce
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

/** File del telefono, della scheda SD e delle chiavette USB, con percorsi assoluti. */
object FonteLocale : Fonte {
    const val PARZIALE = ".explorator-parziale"
    private const val INIZIO = ".copia"

    /** Cartella privata dove si annota ogni copia aperta, per togliere i resti se l'app viene chiusa a metà. */
    @Volatile var registro: File? = null

    private fun parziale(f: File) = f.name.startsWith(INIZIO) && f.name.endsWith(PARZIALE)

    /** Copie rimaste aperte: da leggere all'avvio, prima che ne partano di nuove. */
    fun interrotte(): List<File> = registro?.listFiles().orEmpty().toList()

    /** Se il volume non c'è, l'annotazione resta per la volta dopo. */
    fun pulisci(annotazioni: List<File>) {
        for (n in annotazioni) runCatching {
            val f = File(n.readText())
            if (!parziale(f) || f.parentFile?.isDirectory == true && (f.delete() || !f.exists())) n.delete()
        }
    }

    // Un collegamento simbolico non è una cartella: eliminarlo non deve toccare ciò a cui punta.
    private fun File.aVoce(): Voce {
        val cartella = isDirectory && !Files.isSymbolicLink(toPath())
        return Voce(path, name, cartella, if (cartella) -1 else length(), lastModified())
    }

    override fun elenca(cartella: String): List<Voce> =
        (File(cartella).listFiles() ?: throw if (File(cartella).exists()) AccessDeniedException(cartella) else NoSuchFileException(cartella))
            // Il cestino di un altro volume, copiato qui dentro, è una cartella come le altre.
            .filterNot { it.name.endsWith(PARZIALE) || it.name == Cestino.NOME && cartella in Cestino.radici }.map { it.aVoce() }

    override fun voce(percorso: String): Voce? = File(percorso).takeIf { it.exists() }?.aVoce()

    override fun stesso(a: String, b: String) = a == b || stesso(File(a), File(b))

    override fun figlio(cartella: String, nome: String): String = File(cartella, nome).path

    override fun leggi(percorso: String): InputStream = File(percorso).inputStream()

    override fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura {
        val arrivo = File(cartella, controlla(nome))
        val parziale = File.createTempFile(INIZIO, PARZIALE, File(cartella))
        val nota = registro?.let { r -> File(r, parziale.name).also { n -> runCatching { r.mkdirs(); n.writeText(parziale.path) } } }
        val uscita = FileOutputStream(parziale)
        return object : Scrittura {
            override val flusso = uscita
            override fun conferma(data: Long): String {
                uscita.flush()
                uscita.fd.sync()
                uscita.close()
                if (data > 0) parziale.setLastModified(data)
                // Atomico: finché il nuovo non è al suo posto, il vecchio resta.
                if (sostituisci) Files.move(parziale.toPath(), arrivo.toPath(), ATOMIC_MOVE)
                else Files.move(parziale.toPath(), arrivo.toPath())
                nota?.delete()
                return arrivo.path
            }

            override fun annulla() {
                runCatching { uscita.close() }
                parziale.delete()
                nota?.delete()
            }
        }
    }

    override fun creaCartella(cartella: String, nome: String): String {
        val f = File(cartella, controlla(nome))
        Files.createDirectory(f.toPath())
        return f.path
    }

    override fun rinomina(percorso: String, nome: String): String {
        val da = File(percorso)
        val a = File(da.parentFile, controlla(nome))
        // Su memorie che non distinguono maiuscole e minuscole "foto" e "Foto" sono lo stesso file.
        val soloMaiuscole = da.name != nome && da.name.equals(nome, ignoreCase = true)
        if (a.exists() && !(soloMaiuscole && a.canonicalFile.name.equals(da.canonicalFile.name, true) && stesso(da, a))) {
            throw FileAlreadyExistsException(a.path)
        }
        if (!da.renameTo(a)) throw IOException(percorso)
        return a.path
    }

    private fun stesso(a: File, b: File) = runCatching { Files.isSameFile(a.toPath(), b.toPath()) }.getOrDefault(false)

    override fun elimina(percorso: String) {
        val f = File(percorso)
        try {
            Files.delete(f.toPath())
        } catch (e: DirectoryNotEmptyException) {
            // Resti di copie interrotte: non si vedono negli elenchi, quindi si tolgono qui.
            val resti = f.listFiles().orEmpty()
            if (resti.isEmpty() || !resti.all { it.isFile && parziale(it) }) throw e
            resti.forEach { it.delete() }
            Files.delete(f.toPath())
        }
    }

    override fun spostaDiretto(percorso: String, cartella: String, nome: String): Boolean {
        val arrivo = File(cartella, nome)
        if (arrivo.exists()) return false
        return try {
            Files.move(File(percorso).toPath(), arrivo.toPath(), ATOMIC_MOVE)
            true
        } catch (_: AtomicMoveNotSupportedException) {
            false
        } catch (_: IOException) {
            false // volumi diversi o divieto: ci pensa la copia, che riporta l'errore vero
        }
    }

    override fun cestina(percorso: String) = Cestino.butta(percorso)

    override fun spazio(cartella: String): Long? = File(cartella).let { if (it.totalSpace > 0) it.usableSpace else null }

    private fun controlla(nome: String): String {
        if (nome.isBlank() || nome == "." || nome == ".." || '/' in nome || '\u0000' in nome) throw IOException(nome)
        return nome
    }
}
