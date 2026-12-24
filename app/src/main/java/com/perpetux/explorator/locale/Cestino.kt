package com.perpetux.explorator.locale

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

/** Un elemento nel cestino. [id] è la sua cartella, [file] ciò che contiene. */
data class Cestinato(val id: String, val file: File, val origine: String, val quando: Long)

/**
 * Cestino in ogni volume, così buttare e ripristinare sono solo spostamenti immediati:
 * `.explorator-cestino/<quando>-<n>/origine` (percorso di partenza) e `.../file/<nome>`.
 * Tutto ciò che serve a ripristinare sta sul disco: vale anche dopo aver reinstallato l'app.
 */
object Cestino {
    const val NOME = ".explorator-cestino"

    /** Radici dei volumi montati. */
    @Volatile var radici: List<String> = emptyList()

    fun butta(percorso: String): String {
        val da = File(percorso)
        val radice = radici.filter { percorso.startsWith("$it/") }.maxByOrNull { it.length } ?: throw IOException(percorso)
        val cestino = File(radice, NOME)
        if ((percorso + "/").startsWith(cestino.path + "/")) throw IOException(percorso)
        if (!cestino.isDirectory) {
            Files.createDirectory(cestino.toPath())
            File(cestino, ".nomedia").createNewFile()
        }
        val ora = System.currentTimeMillis()
        val id = generateSequence(0) { it + 1 }.map { File(cestino, "$ora-$it") }.first { it.mkdir() || !it.exists() }
        try {
            File(id, "origine").writeText(percorso)
            val dentro = File(id, "file")
            Files.createDirectory(dentro.toPath())
            Files.move(da.toPath(), File(dentro, da.name).toPath(), ATOMIC_MOVE)
        } catch (e: IOException) {
            pulisci(id)
            throw e
        }
        return id.path
    }

    /** Dal più recente. */
    fun elenca(): List<Cestinato> = radici.flatMap { r ->
        File(r, NOME).listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { leggi(it, r) }
    }.sortedByDescending { it.quando }

    private fun leggi(id: File, radice: String): Cestinato? {
        val file = File(id, "file").listFiles()?.firstOrNull() ?: return null
        val origine = runCatching { File(id, "origine").readText() }.getOrNull()?.ifBlank { null }
        return Cestinato(id.path, file, origine ?: File(radice, file.name).path, id.name.substringBefore('-').toLongOrNull() ?: id.lastModified())
    }

    /** Rimette l'elemento dov'era; se il nome è stato ripreso ne usa uno libero. Restituisce il percorso. */
    fun ripristina(id: String): String {
        val radice = radici.firstOrNull { id.startsWith("$it/$NOME/") } ?: throw IOException(id)
        val c = leggi(File(id), radice) ?: throw IOException(id)
        // Un percorso scritto male non deve portare fuori dal volume.
        val voluto = File(c.origine).takeIf { it.path.startsWith("$radice/") && ".." !in it.path.split('/') } ?: File(radice, c.file.name)
        Files.createDirectories(voluto.parentFile!!.toPath())
        val punto = if (c.file.isDirectory) -1 else voluto.name.lastIndexOf('.')
        val base = if (punto > 0) voluto.name.substring(0, punto) else voluto.name
        val coda = if (punto > 0) voluto.name.substring(punto) else ""
        val arrivo = generateSequence(0) { it + 1 }
            .map { if (it == 0) voluto else File(voluto.parentFile, "$base ($it)$coda") }.first { !Files.exists(it.toPath()) }
        Files.move(c.file.toPath(), arrivo.toPath(), ATOMIC_MOVE)
        pulisci(File(id))
        return arrivo.path
    }

    /** Toglie i resti di un elemento già spostato; non cancella mai un contenuto. */
    private fun pulisci(id: File) {
        File(id, "file").delete()
        if (File(id, "file").exists()) return
        File(id, "origine").delete()
        id.delete()
    }
}
