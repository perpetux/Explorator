package com.perpetux.explorator

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

class App : Application(), ImageLoaderFactory {
    lateinit var coda: Coda
        private set

    override fun onCreate() {
        super.onCreate()
        coda = Coda(this)
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()); add(AnteprimaPdf.Fabbrica()) }
        .crossfade(120)
        .build()
}
