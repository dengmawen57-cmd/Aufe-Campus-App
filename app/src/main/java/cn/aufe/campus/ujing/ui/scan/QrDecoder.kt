package cn.aufe.campus.ujing.ui.scan

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer

/** 每个分析线程独占一个实例。QR 定位点决定方向，无需旋转整帧。 */
internal class QrDecoder {
    private val reader = QRCodeReader()
    private var luma = ByteArray(0)

    fun frame(data: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int): String? {
        if (width <= 0 || height <= 0 || pixelStride != 1 || rowStride < width) return null
        if ((height - 1L) * rowStride + width > data.remaining()) return null
        val input = data.duplicate()
        if (luma.size != width * height) luma = ByteArray(width * height)
        if (rowStride == width) {
            input.get(luma)
        } else {
            val start = input.position()
            repeat(height) { row ->
                input.position(start + row * rowStride)
                input.get(luma, row * width, width)
            }
        }
        return decode(PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false))
    }

    fun photo(pixels: IntArray, width: Int, height: Int): String? {
        val source = RGBLuminanceSource(width, height, pixels)
        return decode(source) ?: decode(source.invert())
    }

    private fun decode(source: LuminanceSource): String? = try {
        reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text?.takeIf { it.isNotBlank() }
    } catch (_: ReaderException) {
        null
    }

    companion object {
        private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

        fun sampleSize(width: Int, height: Int): Int {
            var sample = 1
            while (maxOf(width, height) / sample > 2048) sample *= 2
            return sample
        }
    }
}
