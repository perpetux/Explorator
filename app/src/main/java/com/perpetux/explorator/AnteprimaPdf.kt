package com.perpetux.explorator

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DecodeResult
import coil.decode.Decoder
import coil.decode.ImageSource
import coil.fetch.SourceResult
import coil.request.Options
import coil.size.pxOrElse

/** Prima pagina di un PDF come immagine. Se è protetto o rovinato lancia un errore e resta l'icona. */
class AnteprimaPdf(private val fonte: ImageSource, private val opzioni: Options) : Decoder {
    override suspend fun decode(): DecodeResult {
        val file = fonte.file().toFile()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { d ->
            PdfRenderer(d).use { pdf ->
                pdf.openPage(0).use { pagina ->
                    val larga = opzioni.size.width.pxOrElse { 400 }.coerceIn(64, 600)
                    // Una pagina lunghissima (scontrini) non deve riempire la memoria.
                    val alta = (larga.toLong() * pagina.height / pagina.width).toInt().coerceIn(1, larga * 3)
                    val b = Bitmap.createBitmap(larga, alta, Bitmap.Config.ARGB_8888)
                    b.eraseColor(Color.WHITE)
                    pagina.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return DecodeResult(b.toDrawable(opzioni.context.resources), isSampled = true)
                }
            }
        }
    }

    class Fabbrica : Decoder.Factory {
        override fun create(result: SourceResult, options: Options, imageLoader: ImageLoader): Decoder? =
            if (result.mimeType == "application/pdf") AnteprimaPdf(result.source, options) else null
    }
}
