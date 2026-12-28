package com.perpetux.explorator.link

import java.io.ByteArrayOutputStream

/** Ciò che un lettore musicale mostra di un brano; [traccia] 0 se non fa parte di un elenco. */
data class Brano(val titolo: String, val artista: String? = null, val album: String? = null, val traccia: Int = 0, val copertina: String? = null)

/** Intestazione ID3v2.3 da mettere all'inizio del file; [immagine] è un JPEG. */
fun etichette(b: Brano, immagine: ByteArray?): ByteArray {
    val dentro = ByteArrayOutputStream()
    fun pezzo(nome: String, dati: ByteArray) {
        dentro.write(nome.toByteArray(Charsets.ISO_8859_1))
        for (s in listOf(24, 16, 8, 0)) dentro.write(dati.size ushr s)
        dentro.write(0); dentro.write(0)
        dentro.write(dati)
    }
    // 1: UTF-16 con l'ordine dei byte dichiarato, l'unico che la versione 2.3 ammette per ogni lingua.
    fun testo(nome: String, t: String?) {
        if (!t.isNullOrBlank()) pezzo(nome, byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + t.trim().toByteArray(Charsets.UTF_16LE))
    }
    testo("TIT2", b.titolo)
    testo("TPE1", b.artista)
    testo("TALB", b.album)
    if (b.traccia > 0) testo("TRCK", b.traccia.toString())
    if (immagine != null) pezzo("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + immagine)
    val d = dentro.toByteArray()
    // La lunghezza usa sette bit per byte.
    return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + ByteArray(4) { ((d.size ushr (21 - 7 * it)) and 0x7F).toByte() } + d
}
