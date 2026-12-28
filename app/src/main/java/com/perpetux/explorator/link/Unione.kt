package com.perpetux.explorator.link

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Mette video e audio nello stesso file senza ricodificarli. Da UniDown (MIT, vedi LICENSE-UNIDOWN-MIT.txt). */
fun unisci(video: File, audio: File, arrivo: File, formato: String) {
    val v = MediaExtractor()
    val a = MediaExtractor()
    var m: MediaMuxer? = null
    try {
        v.setDataSource(video.path)
        a.setDataSource(audio.path)
        val fv = traccia(v, "video/")
        val fa = traccia(a, "audio/")
        m = MediaMuxer(arrivo.path, if (formato == "webm") MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        if (fv.containsKey(MediaFormat.KEY_ROTATION)) m.setOrientationHint(fv.getInteger(MediaFormat.KEY_ROTATION))
        val tv = m.addTrack(fv)
        val ta = m.addTrack(fa)
        m.start()
        val pezzo = ByteBuffer.allocate(maxOf(massimo(fv), massimo(fa), 2 * 1024 * 1024))
        copia(v, m, tv, pezzo)
        copia(a, m, ta, pezzo)
        m.stop()
    } catch (e: RuntimeException) {
        throw IOException("unione: ${e.message}", e)
    } finally {
        runCatching { m?.release() }
        v.release()
        a.release()
    }
}

private fun massimo(f: MediaFormat) = if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0

internal fun traccia(e: MediaExtractor, tipo: String): MediaFormat {
    for (i in 0 until e.trackCount) {
        val f = e.getTrackFormat(i)
        if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(tipo)) { e.selectTrack(i); return f }
    }
    throw IOException("manca $tipo")
}

private fun copia(e: MediaExtractor, m: MediaMuxer, traccia: Int, pezzo: ByteBuffer) {
    val i = MediaCodec.BufferInfo()
    while (true) {
        pezzo.clear()
        val n = e.readSampleData(pezzo, 0)
        if (n < 0) return
        i.set(0, n, e.sampleTime, if (e.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        m.writeSampleData(traccia, pezzo, i)
        e.advance()
    }
}
