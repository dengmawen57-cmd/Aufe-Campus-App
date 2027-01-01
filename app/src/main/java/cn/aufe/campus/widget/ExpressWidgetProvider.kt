package cn.aufe.campus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import cn.aufe.campus.R

/**
 * 快递助手桌面 2×2 小组件：四个平台各一个按钮，
 * 点了直接打开快递助手并落到「身份码」页、选中对应平台。
 *
 * 四个按钮的 requestCode 必须不同，否则 extras 不同的 PendingIntent 会互相覆盖。
 */
class ExpressWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidget(context, appWidgetManager, appWidgetId)
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_express)
        views.setOnClickPendingIntent(R.id.express_widget_root, openIntent(context, null, REQ_ROOT))
        views.setOnClickPendingIntent(R.id.express_btn_pdd, openIntent(context, "PDD", REQ_PDD))
        views.setOnClickPendingIntent(R.id.express_btn_taobao, openIntent(context, "TAOBAO", REQ_TAOBAO))
        views.setOnClickPendingIntent(R.id.express_btn_jd, openIntent(context, "JD", REQ_JD))
        views.setOnClickPendingIntent(R.id.express_btn_sf, openIntent(context, "SF", REQ_SF))
        runCatching { manager.updateAppWidget(widgetId, views) }
    }

    private fun openIntent(context: Context, platform: String?, requestCode: Int): PendingIntent {
        val intent = Intent().apply {
            setClassName(context.packageName, "com.aggapp.app.ui.MainActivity")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (platform != null) putExtra("open_id_platform", platform)
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val REQ_ROOT = 200
        private const val REQ_PDD = 201
        private const val REQ_TAOBAO = 202
        private const val REQ_JD = 203
        private const val REQ_SF = 204
    }
}
