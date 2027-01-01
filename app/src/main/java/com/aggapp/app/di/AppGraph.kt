package com.aggapp.app.di

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aggapp.app.ui.ExpressViewModel
import com.aggapp.app.ui.MainViewModel
import com.aggapp.app.ui.MineViewModel
import com.aggapp.core.model.Platform
import com.aggapp.core.storage.CredentialStore
import com.aggapp.platform.api.PlatformAdapter
import com.aggapp.platform.jd.JdAdapter
import com.aggapp.platform.pdd.PddAdapter
import com.aggapp.platform.pdd.PddAntiContent
import com.aggapp.platform.pdd.PddQrClient
import com.aggapp.platform.sf.SfAdapter
import com.aggapp.platform.taobao.TaobaoAdapter

/** 平台注册表：按 Platform 枚举收集适配器。 */
class PlatformRegistry(val adapters: Map<Platform, PlatformAdapter>)

/**
 * 依赖容器（替掉原工程的 Hilt）。
 *
 * 原仓库用 Hilt 注入 PlatformAdapter / SessionRepository / ViewModel；
 * 并进 SchedR 后不引入注解处理器，改成进程内单例，构造顺序与 Hilt 生成的图一致。
 * 入口：SchedR 的 TimetableApp 调 [MsqBootstrap.install] → [init]。
 */
object AppGraph {

    @Volatile private var appCtx: Context? = null

    lateinit var store: CredentialStore private set
    lateinit var sessionRepo: SessionRepository private set
    lateinit var registry: PlatformRegistry private set
    lateinit var pddQrClient: PddQrClient private set

    val context: Context get() = requireNotNull(appCtx) { "AppGraph 未初始化" }

    /** 后台 Worker 可能先于任何界面跑到这里：没初始化就安静跳过。 */
    val ready: Boolean get() = appCtx != null

    fun init(ctx: Context) {
        if (appCtx != null) return
        val app = ctx.applicationContext
        appCtx = app

        store = CredentialStore(app)
        sessionRepo = SessionRepository(store)

        val anti = PddAntiContent(app)
        val pdd = PddAdapter(anti)
        val taobao = TaobaoAdapter(app.getSharedPreferences("taobao_mtop_tk", Context.MODE_PRIVATE))
        val jd = JdAdapter()
        val sf = SfAdapter()

        registry = PlatformRegistry(
            mapOf(
                Platform.PDD to pdd,
                Platform.TAOBAO to taobao,
                Platform.JD to jd,
                Platform.SF to sf,
            ),
        )
        pddQrClient = PddQrClient(anti)
    }

    fun mainFactory(initialPlatform: Platform? = null): ViewModelProvider.Factory = viewModelFactory {
        initializer { MainViewModel(registry, sessionRepo, context, initialPlatform) }
    }

    fun expressFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer { ExpressViewModel(registry, sessionRepo, context) }
    }

    fun mineFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer { MineViewModel(registry, sessionRepo, pddQrClient, context) }
    }
}
