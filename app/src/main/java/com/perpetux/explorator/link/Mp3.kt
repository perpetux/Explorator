package com.perpetux.explorator.link

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

/** LAME, che Android non ha: decodificare sa farlo da sé. */
internal object Lame {
    val disponibile by lazy { runCatching { System.loadLibrary("mp3") }.isSuccess }
    @JvmStatic external fun apri(frequenza: Int, canali: Int, kbps: Int): Long
    @JvmStatic external fun codifica(g: Long, pcm: ShortArray, n: Int, arrivo: ByteArray): Int
    @JvmStatic external fun fine(g: Long, arrivo: ByteArray): Int
    @JvmStatic external fun chiudi(g: Long)
}

private const val KBPS = 192
private const val ATTESA = 10_000L

/** Mette in [arrivo] l'audio di [ingresso] (anche un video) come MP3, preceduto da [intestazione]. */
suspend fun inMp3(ingresso: File, arrivo: File, intestazione: ByteArray, respiro: suspend () -> Unit) = withContext(Dispatchers.Default) {
    if (!Lame.disponibile) throw IOException("MP3")
    val e = MediaExtractor()
    var d: MediaCodec? = null
    var g = 0L
    try {
        e.setDataSource(ingresso.path)
        val f = traccia(e, "audio/")
        f.setInteger(MediaFormat.KEY_AAC_MAX_OUTPUT_CHANNEL_COUNT, 2)
        d = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
        d.configure(f, null, null, 0)
        d.start()
        val info = MediaCodec.BufferInfo()
        var canali = 0
        var pcm = ShortArray(0)
        var mp3 = ByteArray(0)
        var letto = false
        var finito = false
        var scritti = 0L
        arrivo.outputStream().buffered().use { o ->
            o.write(intestazione)
            while (!finito) {
                respiro()
                if (!letto) {
                    val i = d.dequeueInputBuffer(ATTESA)
                    if (i >= 0) {
                        val n = e.readSampleData(d.getInputBuffer(i)!!, 0)
                        letto = n < 0
                        d.queueInputBuffer(i, 0, maxOf(n, 0), maxOf(e.sampleTime, 0), if (letto) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!letto) e.advance()
                    }
                }
                val i = d.dequeueOutputBuffer(info, ATTESA)
                if (i < 0) continue
                if (info.size > 0) {
                    if (g == 0L) {
                        canali = d.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        g = Lame.apri(d.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE), minOf(canali, 2), KBPS)
                        if (g == 0L) throw IOException("MP3")
                    }
                    val s = d.getOutputBuffer(i)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val campioni = s.remaining()
                    if (pcm.size < campioni) {
                        pcm = ShortArray(campioni)
                        mp3 = ByteArray(campioni * 5 / 4 + 7200)
                    }
                    s.get(pcm, 0, campioni)
                    if (canali > 2) inDue(pcm, campioni / canali, canali)
                    val n = Lame.codifica(g, pcm, campioni / canali, mp3)
                    if (n < 0) throw IOException("MP3 $n")
                    o.write(mp3, 0, n)
                    scritti += n
                }
                d.releaseOutputBuffer(i, false)
                finito = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            }
            if (g == 0L) throw IOException("MP3: audio vuoto")
            if (mp3.size < 7200) mp3 = ByteArray(7200)
            val n = Lame.fine(g, mp3)
            if (n > 0) o.write(mp3, 0, n)
            if (scritti + n <= 0) throw IOException("MP3: audio vuoto")
        }
    } catch (x: kotlinx.coroutines.CancellationException) { throw x
    } catch (x: RuntimeException) { throw IOException("MP3: ${x.message}", x)
    } finally {
        if (g != 0L) Lame.chiudi(g)
        runCatching { d?.release() }
        e.release()
    }
}

/** Da più canali a due: davanti, centro (la voce) e dietro; senza i bassi, che da soli distorcono. */
internal fun inDue(pcm: ShortArray, n: Int, canali: Int) {
    for (i in 0 until n) {
        val x = i * canali
        val centro = if (canali == 3 || canali >= 5) pcm[x + 2] * .5f else 0f
        val dietro = when { canali == 4 -> 2; canali == 5 -> 3; canali >= 6 -> 4; else -> -1 }
        fun lato(k: Int) = (pcm[x + k] * .7f + centro + if (dietro >= 0) pcm[x + dietro + k] * .35f else 0f).toInt().coerceIn(-32768, 32767).toShort()
        val s = lato(0)
        val d = lato(1)
        pcm[i * 2] = s
        pcm[i * 2 + 1] = d
    }
}

/** Un quadrato preso dal centro, in JPEG; nullo se il file non è un'immagine. */
internal fun copertina(f: File): ByteArray? {
    val b = BitmapFactory.decodeFile(f.path) ?: return null
    val lato = minOf(b.width, b.height)
    val q = Bitmap.createBitmap(b, (b.width - lato) / 2, (b.height - lato) / 2, lato, lato)
    val r = if (lato > 600) Bitmap.createScaledBitmap(q, 600, 600, true) else q
    return ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}
