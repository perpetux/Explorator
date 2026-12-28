package com.perpetux.explorator.telegram

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.IOException

/** Immagine piccola di un file di Telegram, per Coil. */
data class Miniatura(val percorso: String) {
    class Chiave : Keyer<Miniatura> {
        override fun key(data: Miniatura, options: Options) = data.percorso
    }

    class Fabbrica(private val fonte: FonteTelegram) : Fetcher.Factory<Miniatura> {
        override fun create(data: Miniatura, options: Options, imageLoader: ImageLoader) = Fetcher {
            val f = runInterruptible(Dispatchers.IO) { fonte.miniatura(data.percorso) } ?: throw IOException(data.percorso)
            SourceResult(ImageSource(File(f).toOkioPath()), null, DataSource.DISK)
        }
    }
}
