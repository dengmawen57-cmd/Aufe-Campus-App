package cn.aufe.campus.ujing

import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import cn.aufe.campus.ujing.data.ujing.UJingStore
import cn.aufe.campus.ujing.ui.theme.TimetableTheme
import cn.aufe.campus.ujing.ui.ujing.UJingScreen
import cn.aufe.campus.ujing.ui.ujing.UJingViewModel

/**
 * 独立版入口：打开即 U净（饮水 / 洗浴 / 洗衣 / 吹风）。
 *
 * 类名保持 cn.aufe.campus.ujing.MainActivity，因为 WasherWatch 的通知
 * PendingIntent 是通过 Class.forName 反射这个类名打开主页的。
 */
class MainActivity : ComponentActivity() {

    private val viewModel: UJingViewModel by viewModels {
        UJingViewModel.Factory(UJingStore(applicationContext))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 首帧前的窗口底色跟随主 App 全局深浅色设置，避免固定浅色时仍闪深色
        val dark = cn.aufe.campus.data.local.AppearancePrefs.resolveDark(this)
        window.setBackgroundDrawable(
            ColorDrawable(if (dark) 0xFF0B0B0B.toInt() else 0xFFEDEDF1.toInt())
        )
        enableEdgeToEdge()
        setContent {
            TimetableTheme {
                UJingScreen(viewModel)
            }
        }
    }
}
