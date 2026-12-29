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
import okhttp3.OkHttpClient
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
        val rimasti = link.rimasti()
        thread {
            // Fino alla 0.3.1 i pezzi stavano qui.
            File(cacheDir, "link").deleteRecursively()
            for (r in rimasti) link.riprendi(r)?.let { coda.riprendi(it) }
        }
        val t = Telegram(this, filoTelegram())
        telegram = FonteTelegram(t, Indice(this))
        t.suUscita = { telegram.dimentica() }
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()); add(AnteprimaPdf.Fabbrica()); add(Miniatura.Chiave()); add(Miniatura.Fabbrica(telegram)) }
        // Alcuni siti rifiutano le miniature a chi si presenta con il nome della libreria.
        .okHttpClient {
            OkHttpClient.Builder().addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", "Explorator").build()) }.build()
        }
        .crossfade(120)
        .build()
}
