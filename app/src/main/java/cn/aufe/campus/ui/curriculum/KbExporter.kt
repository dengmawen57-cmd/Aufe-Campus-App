package cn.aufe.campus.ui.curriculum

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import cn.aufe.campus.data.model.KbLesson
import cn.aufe.campus.util.ScheduleUtils
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 课表导出（v1.25.0）。
 *
 * 教务网页的「导出课表」是 html2canvas + pdfMake 在浏览器里截屏成 PDF。
 * App 里没有浏览器那一套，直接用 Canvas 按同样的版式画一张 PNG：
 * 表头 + 11 节 × 7 天网格 + 课程名/教室，保存到应用专属目录再走 FileProvider 分享。
 *
 * 不申请存储权限：写 `getExternalFilesDir("exports")`，卸载即清，也不污染相册。
 */
object KbExporter {

    private const val W = 1500
    private const val HEAD_H = 150
    private const val DAY_H = 46
    private const val ROW_H = 108
    private const val LEFT_W = 118
    private const val PAD = 24
    private const val FOOT_H = 56

    private val palette = intArrayOf(
        0xFFE8F1FB.toInt(), 0xFFFCE9EE.toInt(), 0xFFE9F6EC.toInt(), 0xFFFFF2E2.toInt(),
        0xFFEFEAF8.toInt(), 0xFFE4F6F8.toInt(), 0xFFFFF9E0.toInt(), 0xFFF6EAF8.toInt()
    )

    /** 画一张 [week] 周的课表；[week] <= 0 表示不分周，所有课都画 */
    fun export(
        context: Context,
        title: String,
        subtitle: String,
        lessons: List<KbLesson>,
        week: Int = 0
    ): File {
        val bmp = render(title, subtitle, lessons, week)
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = title.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(20)
        val file = File(dir, "课表_${safe}_$stamp.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享课表"))
    }

    // ---------------- 绘制 ----------------

    fun render(title: String, subtitle: String, lessons: List<KbLesson>, week: Int): Bitmap {
        val rows = ScheduleUtils.MAX_SESSION
        val height = HEAD_H + DAY_H + rows * ROW_H + FOOT_H + PAD
        val bmp = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
        val cellW = (W - PAD * 2 - LEFT_W) / 7f

        // 标题
        bold.color = 0xFF1A1C1E.toInt()
        bold.textSize = 40f
        c.drawText(title, PAD.toFloat(), 62f, bold)
        paint.color = 0xFF5F6368.toInt()
        paint.textSize = 24f
        val sub = buildString {
            append(subtitle)
            if (week > 0) append("  ·  第 ").append(week).append(" 周")
        }
        c.drawText(sub, PAD.toFloat(), 100f, paint)
        paint.color = 0xFF9AA0A6.toInt()
        paint.textSize = 20f
        c.drawText("安徽财经大学 · 安财校园通导出", PAD.toFloat(), 132f, paint)

        val top = HEAD_H.toFloat()
        // 表头
        bold.textSize = 22f
        bold.color = 0xFF1A1C1E.toInt()
        c.drawText("节次", PAD + LEFT_W / 2f - 22f, top + 30f, bold)
        for (d in 1..7) {
            val label = "周" + "一二三四五六日"[d - 1]
            val x = PAD + LEFT_W + (d - 1) * cellW + cellW / 2f - 24f
            c.drawText(label, x, top + 30f, bold)
        }

        val gridTop = top + DAY_H
        // 网格线
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE3E6EA.toInt()
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        for (r in 0..rows) {
            val y = gridTop + r * ROW_H
            c.drawLine(PAD.toFloat(), y, (W - PAD).toFloat(), y, line)
        }
        for (col in 0..7) {
            val x = PAD + LEFT_W + col * cellW
            c.drawLine(x, gridTop, x, gridTop + rows * ROW_H, line)
        }
        c.drawLine(PAD.toFloat(), gridTop, PAD.toFloat(), gridTop + rows * ROW_H, line)

        // 节次列
        paint.color = 0xFF5F6368.toInt()
        paint.textSize = 20f
        for (s in 1..rows) {
            val y = gridTop + (s - 1) * ROW_H
            val t = ScheduleUtils.sessionTime(s)
            paint.color = 0xFF1A1C1E.toInt()
            c.drawText("第${s}节", PAD + 12f, y + 42f, paint)
            if (t != null) {
                paint.color = 0xFF9AA0A6.toInt()
                paint.textSize = 17f
                c.drawText(t.first, PAD + 12f, y + 66f, paint)
                c.drawText(t.second, PAD + 12f, y + 86f, paint)
                paint.textSize = 20f
            }
        }

        // 课程块
        lessons.forEach { l ->
            if (week > 0 && !l.inWeek(week)) return@forEach
            if (l.day !in 1..7 || l.start !in 1..rows) return@forEach
            val span = l.span.coerceIn(1, rows - l.start + 1)
            val left = PAD + LEFT_W + (l.day - 1) * cellW + 3f
            val right = left + cellW - 6f
            val topY = gridTop + (l.start - 1) * ROW_H + 3f
            val bottomY = topY + span * ROW_H - 6f

            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette[(l.courseName.hashCode() and 0x7fffffff) % palette.size]
            }
            c.drawRoundRect(RectF(left, topY, right, bottomY), 10f, 10f, bg)

            val textX = left + 10f
            var ty = topY + 26f
            bold.textSize = 20f
            bold.color = 0xFF1A1C1E.toInt()
            val lines = wrap(l.courseName, cellW - 22f, bold)
            for (ln in lines.take(maxLines(span))) {
                c.drawText(ln, textX, ty, bold)
                ty += 24f
            }
            paint.textSize = 17f
            paint.color = 0xFF5F6368.toInt()
            if (l.teacher.isNotBlank() && ty + 4f < bottomY - 4f) {
                c.drawText(ellipsis(l.teacher, cellW - 22f, paint), textX, ty + 4f, paint)
                ty += 21f
            }
            val place = listOf(l.building, l.room).filter { it.isNotBlank() }.joinToString(" ")
            if (place.isNotBlank() && ty + 4f < bottomY - 4f) {
                c.drawText(ellipsis(place, cellW - 22f, paint), textX, ty + 4f, paint)
            }
        }

        // 页脚
        paint.color = 0xFFB0B4B8.toInt()
        paint.textSize = 18f
        val foot = "共 ${lessons.size} 个上课时段  ·  导出于 " +
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
        c.drawText(foot, PAD.toFloat(), gridTop + rows * ROW_H + 36f, paint)

        return bmp
    }

    private fun maxLines(span: Int): Int = when {
        span >= 3 -> 3
        span == 2 -> 2
        else -> 2
    }

    private fun wrap(text: String, maxWidth: Float, paint: Paint): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            if (paint.measureText(sb.toString()) > maxWidth) {
                sb.deleteCharAt(sb.length - 1)
                if (sb.isNotEmpty()) out.add(sb.toString())
                sb.setLength(0)
                sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    private fun ellipsis(text: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxWidth) return text
        var s = text
        while (s.length > 1 && paint.measureText("$s…") > maxWidth) {
            s = s.dropLast(1)
        }
        return "$s…"
    }
}
