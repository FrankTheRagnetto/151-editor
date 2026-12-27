package com.the151universe.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException

/** Le foto e i video scelti sul telefono: l'anteprima della scheda in arrivo e il JPEG per i formati che il PC non apre. */
object FotoTelefono {
    /** Quanto è girata una foto (EXIF), come trasformazione; lo specchio delle fotocamere frontali compreso. */
    private fun verso(ctx: Context, u: Uri): Matrix = Matrix().apply {
        when (ctx.contentResolver.openInputStream(u)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }

    /** La foto in JPEG a piena risoluzione, qualità 95, dritta come la si vede (HEIC, AVIF…: il PC non le apre, #n8h6), in un
     *  file da cancellare dopo. Il trasparente diventa carta bianca. Non si legge → eccezione, il caricamento lo dice. */
    fun inJpeg(ctx: Context, u: Uri): File {
        val f = File.createTempFile("disegno", ".jpg", ctx.cacheDir)
        try {
            var b = if (Build.VERSION.SDK_INT >= 28)   // ImageDecoder raddrizza da solo
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, u)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            else {
                val b0 = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } ?: throw IOException("can't read this photo")
                Bitmap.createBitmap(b0, 0, 0, b0.width, b0.height, verso(ctx, u), true)
            }
            if (b.hasAlpha()) b = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { c ->
                Canvas(c).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) } }
            if (!f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }) throw IOException("can't convert this photo")
            return f
        } catch (e: OutOfMemoryError) { f.delete(); throw IOException("this photo is too big for the phone's memory")
        } catch (e: Exception) { f.delete(); throw e }
    }

    /** L'anteprima di una foto (o un fotogramma a 1 s di un video), 640 px, dritta, in cache col nome «a-[nome]» come quelle
     *  del PC; null se non si legge (la scheda mostra l'icona). Mai sullo schermo. */
    fun miniatura(ctx: Context, u: Uri, nome: String): String? = runCatching {
        val cr = ctx.contentResolver
        val video = cr.getType(u)?.startsWith("video/") == true
        val b = if (video) {
            val mm = MediaMetadataRetriever()
            val b0 = try { mm.setDataSource(ctx, u); mm.getFrameAtTime(1_000_000) ?: mm.frameAtTime } finally { mm.release() } ?: return null
            val s = 640f / maxOf(b0.width, b0.height)
            if (s < 1f) Bitmap.createScaledBitmap(b0, (b0.width * s).toInt(), (b0.height * s).toInt(), true) else b0
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 640) k *= 2
            val b0 = cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) } ?: return null
            val s = 640f / maxOf(b0.width, b0.height)
            Bitmap.createBitmap(b0, 0, 0, b0.width, b0.height, verso(ctx, u).apply { if (s < 1f) postScale(s, s) }, true)
        }
        val cache = File(ctx.cacheDir, "tasca").apply { mkdirs() }
        val f = File(cache, "a-$nome"); val t = File(cache, ".a-$nome.part")
        t.outputStream().use { b.compress(if (video) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, if (video) 85 else 100, it) }
        if (t.renameTo(f)) nome else null
    }.getOrNull()
}
