package com.perpetux.explorator

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.perpetux.explorator.locale.Cestino
import com.perpetux.explorator.ui.Icone
import java.io.File

data class Luogo(
    val percorso: String, val nome: String, val icona: ImageVector,
    val totale: Long = 0, val libero: Long = 0, val volume: Boolean = false, val preferito: Boolean = false,
)

@Volatile private var internaVista: File? = null

/**
 * Memoria interna. Quando si toglie una scheda Android rimonta tutto e per qualche istante risponde /sdcard:
 * con quel percorso le cartelle aperte non apparterrebbero più a nessun volume.
 */
val memoriaInterna: File get() {
    val ora = Environment.getExternalStorageDirectory()
    if (ora.path.startsWith("/storage/")) internaVista = ora
    return internaVista ?: ora
}

/** Volume che contiene [percorso]. */
fun List<Luogo>.volume(percorso: String) = filter { it.volume && (percorso + "/").startsWith(it.percorso + "/") }.maxByOrNull { it.percorso.length }

/** Percorso come lo legge una persona: il volume per nome. */
fun List<Luogo>.leggibile(percorso: String) = volume(percorso)?.let { it.nome + percorso.removePrefix(it.percorso) } ?: percorso

/** [altrove] riconosce i preferiti che non sono cartelle del telefono. */
fun cercaLuoghi(c: Context, preferiti: List<String>, altrove: (String) -> Luogo? = { null }): List<Luogo> {
    val interna = memoriaInterna
    fun volume(f: File, nome: String, i: ImageVector) = Luogo(f.path, nome, i, f.totalSpace, f.usableSpace, true)
    val r = mutableListOf(volume(interna, c.getString(R.string.telefono), Icone.tel))
    for (v in c.getSystemService(StorageManager::class.java).storageVolumes) {
        val radice = if (v.isPrimary) null else radice(v)
        if (radice != null && r.none { it.percorso == radice.path }) {
            r += volume(radice, v.getDescription(c) ?: radice.name, if (radice.path.startsWith("/mnt/")) Icone.usb else Icone.sd)
        }
    }
    Cestino.radici = r.map { it.percorso }
    fun cartella(tipo: String, nome: Int, i: ImageVector) {
        val f = File(interna, tipo)
        if (f.isDirectory) r += Luogo(f.path, c.getString(nome), i)
    }
    cartella(Environment.DIRECTORY_DCIM, R.string.foto, Icone.img)
    cartella(Environment.DIRECTORY_DOWNLOADS, R.string.download, Icone.scarica)
    cartella(Environment.DIRECTORY_DOCUMENTS, R.string.documenti, Icone.doc)
    for (p in preferiti) if (r.none { it.percorso == p }) {
        val l = altrove(p) ?: if (File(p).isDirectory) Luogo(p, File(p).name, Icone.cart, preferito = true) else null
        if (l != null) r += l
    }
    return r
}

/** Schede SD in /storage, chiavette USB in /mnt/media_rw; nullo se il volume non si può leggere. */
private fun radice(v: StorageVolume): File? {
    if (v.state != Environment.MEDIA_MOUNTED && v.state != Environment.MEDIA_MOUNTED_READ_ONLY) return null
    val diretta = if (Build.VERSION.SDK_INT >= 30) v.directory else null
    return listOfNotNull(diretta, v.uuid?.let { File("/storage/$it") }).firstOrNull { it.canRead() }
}

/** Avvisa quando una scheda o una chiavetta compare o sparisce; restituisce come smettere. */
fun osservaVolumi(c: Context, cambiati: () -> Unit): () -> Unit {
    if (Build.VERSION.SDK_INT >= 30) {
        val sm = c.getSystemService(StorageManager::class.java)
        val o = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = cambiati()
        }
        sm.registerStorageVolumeCallback(c.mainExecutor, o)
        return { sm.unregisterStorageVolumeCallback(o) }
    }
    val o = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = cambiati()
    }
    val f = IntentFilter().apply {
        for (a in listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL)) addAction(a)
        addDataScheme("file")
    }
    ContextCompat.registerReceiver(c, o, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    return { c.unregisterReceiver(o) }
}
