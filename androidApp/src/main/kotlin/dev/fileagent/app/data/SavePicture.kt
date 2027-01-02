package dev.fileagent.app.data

import android.graphics.Bitmap
import java.io.IOException
import java.io.OutputStream

/** Writes this picture to [out]. Android only returns false when it didn't fit, so that is made a failure here. */
fun Bitmap.writeTo(out: OutputStream, format: Bitmap.CompressFormat) {
    if (!compress(format, 85, out)) throw IOException("Couldn't save the picture")
}
