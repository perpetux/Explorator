package com.perpetux.explorator

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.perpetux.explorator.locale.FonteLocale
import java.io.File
import kotlin.concurrent.thread

class App : Application(), ImageLoaderFactory {
    lateinit var coda: Coda
        private set

    override fun onCreate() {
        super.onCreate()
        FonteLocale.registro = File(filesDir, "copie")
        val interrotte = FonteLocale.interrotte()
        if (interrotte.isNotEmpty()) thread { FonteLocale.pulisci(interrotte) }
        coda = Coda(this)
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()); add(AnteprimaPdf.Fabbrica()) }
        .crossfade(120)
        .build()
}
