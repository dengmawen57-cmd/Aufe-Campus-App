package com.aggapp.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aggapp.app.di.AppGraph
import com.aggapp.app.notify.ExpressOpenRequest
import com.aggapp.app.ui.theme.AggTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.schedule.rachelding.ui.common.GlassTabBar
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface

/**
 * 快递独立版宿主（三 tab：身份码 / 快递 / 我的）。
 *
 * 原为 SchedR 内的覆盖层 + 独立 Activity 双入口，独立成包后只保留本 Activity：
 * 启动默认落在「快递」页；点取件码通知（open_express extra）也直接落到快递页。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 与 Composition 里的深浅主题一致：启动窗口底色跟随主 App 全局深浅色设置
        val dark = cn.aufe.campus.data.local.AppearancePrefs.resolveDark(this)
        window.setBackgroundDrawable(
            ColorDrawable(if (dark) 0xFF0B0B0B.toInt() else 0xFFEDEDF1.toInt())
        )
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        // 小组件带平台进来：首帧直接落「身份码」页并选中该平台，
        // 不再先组合「快递」页（ExpressViewModel 启动即拉四平台包裹列表，会占住网络/拼多多请求锁）
        val startPlatform = platformFromIntent(intent)
        setContent {
            AggTheme {
                SyncSystemBarIcons()
                AggScaffold(
                    onExit = { finish() },
                    initialTab = if (startPlatform != null) 0 else 1,
                    initialPlatform = startPlatform,
                )
            }
        }
    }

    private fun platformFromIntent(intent: Intent?): com.aggapp.core.model.Platform? =
        intent?.getStringExtra("open_id_platform")?.let { key ->
            com.aggapp.core.model.Platform.entries.firstOrNull { it.name == key }
        }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** 取件码通知被点开：让界面直接落到快递页；小组件身份码入口：落到对应平台身份码 */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("open_express", false) == true) {
            ExpressOpenRequest.pending = true
        }
        platformFromIntent(intent)?.let { ExpressOpenRequest.pendingPlatform = it }
    }
}

/** 三个 tab：身份码 / 快递 / 我的。id 用 0..2，和 GlassTabBar 的 selectedId 对应。 */
private val AggTabs = listOf(
    Triple(0, Icons.Filled.QrCode2, "身份码"),
    Triple(1, Icons.Filled.LocalShipping, "快递"),
    Triple(2, Icons.Filled.Person, "我的"),
)

@Composable
fun AggScaffold(
    /** 关闭整个快递界面（返回键退出 App） */
    onExit: () -> Unit = {},
    /** 默认落在哪个 tab：0 身份码 / 1 快递 / 2 我的 —— 按需求默认快递 */
    initialTab: Int = 1,
    /** 小组件指定平台时：直接选中该平台（身份码页首屏出码不等其他平台） */
    initialPlatform: com.aggapp.core.model.Platform? = null,
) {
    var tab by remember { mutableStateOf(initialTab) }
    val backdrop = rememberLayerBackdrop()
    val mainVm: MainViewModel = viewModel(factory = AppGraph.mainFactory(initialPlatform))

    // 取件码通知点开：落到快递页
    LaunchedEffect(ExpressOpenRequest.pending) {
        if (ExpressOpenRequest.pending) {
            ExpressOpenRequest.pending = false
            tab = 1
        }
    }

    // 桌面小组件「身份码」：落到身份码页并选中对应平台
    LaunchedEffect(ExpressOpenRequest.pendingPlatform) {
        val p = ExpressOpenRequest.pendingPlatform
        if (p != null) {
            ExpressOpenRequest.pendingPlatform = null
            mainVm.select(p)
            tab = 0
        }
    }

    // 三个页面下按返回都退出整个界面，而不是回上一个 tab
    androidx.activity.compose.BackHandler(enabled = true) { onExit() }

    Box(Modifier.fillMaxSize().background(CdsSurface.s0)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            when (tab) {
                0 -> IdCodeScreen(mainVm)
                2 -> MineScreen()
                else -> ExpressScreen(
                    onOpenPlatformCode = { platform ->
                        // 点包裹上的平台标识 → 切到身份码并选中该平台
                        mainVm.select(platform)
                        tab = 0
                    },
                )
            }
        }

        GlassTabBar(
            tabs = AggTabs,
            selectedId = tab,
            onTabSelected = { tab = it },
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = CdsSpace.sm),
        )
    }
}
