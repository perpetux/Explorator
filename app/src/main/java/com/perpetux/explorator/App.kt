package com.perpetux.explorator

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.perpetux.explorator.link.Link
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.telegram.FonteTelegram
import com.perpetux.explorator.telegram.Indice
import com.perpetux.explorator.telegram.Miniatura
import com.perpetux.explorator.telegram.Telegram
import com.perpetux.explorator.telegram.filoTelegram
import java.io.File
import kotlin.concurrent.thread

class App : Application(), ImageLoaderFactory {
    lateinit var coda: Coda
        private set

    lateinit var telegram: FonteTelegram
        private set

    lateinit var link: Link
        private set

    override fun onCreate() {
        super.onCreate()
        FonteLocale.registro = File(filesDir, "copie")
        val interrotte = FonteLocale.interrotte()
        if (interrotte.isNotEmpty()) thread { FonteLocale.pulisci(interrotte) }
        coda = Coda(this)
        link = Link(this)
        link.pulisci()
        val t = Telegram(this, filoTelegram())
        telegram = FonteTelegram(t, Indice(this))
        t.suUscita = { telegram.dimentica() }
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()); add(AnteprimaPdf.Fabbrica()); add(Miniatura.Chiave()); add(Miniatura.Fabbrica(telegram)) }
        .crossfade(120)
        .build()
}
