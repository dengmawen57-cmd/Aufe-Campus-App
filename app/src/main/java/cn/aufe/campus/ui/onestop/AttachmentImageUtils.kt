package cn.aufe.campus.ui.onestop

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

/** 图片附件校验结果（v1.30.0：从 OneStopViewModel 抽出供问题上报 / 失物招领共用） */
internal data class PreparedImage(
    val fileName: String = "",
    val mimeType: String = "",
    val bytes: ByteArray = ByteArray(0),
    val error: String? = null,
)

private val ALLOWED_IMAGE_MIMES = setOf(
    "image/png",
    "image/jpeg",
    "image/gif",
    "image/bmp",
)

/** 读取并校验所选图片：大小上限 / 仅 PNG JPG GIF BMP / 文件非空 */
internal fun readValidatedImage(context: Context, uri: Uri, maxMb: Int): PreparedImage {
    val resolver = context.contentResolver
    val rawMime = resolver.getType(uri)?.lowercase().orEmpty()
    var displayName = "image_${System.currentTimeMillis()}.jpg"
    var declaredSize = -1L

    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) declaredSize = cursor.getLong(sizeIdx)
        }
    }

    val maxBytes = maxMb.toLong().coerceAtLeast(1L) * 1024L * 1024L
    if (declaredSize > maxBytes) {
        return PreparedImage(error = "图片「$displayName」超过单文件 ${maxMb}MB 上限")
    }

    val bytes = try {
        resolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    } ?: return PreparedImage(error = "无法读取所选图片「$displayName」")

    if (bytes.isEmpty()) {
        return PreparedImage(error = "图片「$displayName」为空文件")
    }
    if (bytes.size.toLong() > maxBytes) {
        return PreparedImage(error = "图片「$displayName」超过单文件 ${maxMb}MB 上限")
    }

    val detectedMime = sniffImageMime(bytes) ?: rawMime
    if (detectedMime !in ALLOWED_IMAGE_MIMES) {
        return PreparedImage(error = "仅支持 PNG / JPG / GIF / BMP 图片附件")
    }

    val finalName = ensureImageExtension(displayName, detectedMime)
    return PreparedImage(fileName = finalName, mimeType = detectedMime, bytes = bytes)
}

private fun sniffImageMime(bytes: ByteArray): String? {
    if (bytes.size < 4) return null
    // PNG: 89 50 4E 47
    if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
        return "image/png"
    }
    // JPEG: FF D8 FF
    if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
        return "image/jpeg"
    }
    // GIF: 47 49 46 38
    if (bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() && bytes[3] == 0x38.toByte()) {
        return "image/gif"
    }
    // BMP: 42 4D
    if (bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()) {
        return "image/bmp"
    }
    return null
}

private fun ensureImageExtension(name: String, mime: String): String {
    val ext = when (mime) {
        "image/png" -> ".png"
        "image/gif" -> ".gif"
        "image/bmp" -> ".bmp"
        else -> ".jpg"
    }
    val lower = name.lowercase()
    return if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".gif") || lower.endsWith(".bmp")) {
        name
    } else {
        "$name$ext"
    }
}
