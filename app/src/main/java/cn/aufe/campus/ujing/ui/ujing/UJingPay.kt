package cn.aufe.campus.ujing.ui.ujing

import android.app.Activity
import com.alipay.sdk.app.PayTask
import java.util.concurrent.Executors

/**
 * U净 收银台 —— 支付宝 App 支付。
 *
 * 对照官方 cashierNew.js 的 pullUpPayModule：
 *   支付宝 → ujingalipay.alipay({params:{orderInfo}, isShowPayLoading:true})
 *
 * 也就是说只要服务端给的 orderInfo 签名串（alipay.trade.app.pay），
 * 直接交给 PayTask 就能拉起支付宝客户端收银台，不需要额外授权。
 */
object UJingPay {

    /** 支付宝 App 支付：orderInfo 是 alipay.trade.app.pay 的签名串。 */
    fun payAlipay(activity: Activity, orderInfo: String, onResult: (Boolean, String) -> Unit) {
        if (orderInfo.isBlank()) {
            onResult(false, "支付宝支付参数为空")
            return
        }
        // PayTask 内部是阻塞调用，必须放到后台线程，否则会卡住主线程
        Executors.newSingleThreadExecutor().execute {
            val result = runCatching { PayTask(activity).payV2(orderInfo, true) }.getOrNull()
            val ok = result?.get("resultStatus") == "9000"
            val memo = result?.get("memo").orEmpty()
            activity.runOnUiThread {
                onResult(
                    ok,
                    if (ok) "支付成功" else memo.ifBlank { "支付未完成（${result?.get("resultStatus")}）" },
                )
            }
        }
    }
}
