package cn.aufe.campus.ujing.data.ujing

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * U净 共享设备平台客户端。
 *
 * 协议来源：/sdcard/Download/U净实验台/交接报告.md + src/UJingClient.java
 *
 * 两套鉴权通道不可混用（这是最容易踩的坑）：
 *   · Weex 原生通道（BA/DA/FA）→ URL = 网关 + 路径
 *   · H5 容器通道（CA）        → URL = 网关 + "CA/" + 路径
 *
 * 响应约定：
 *   code == 0                       成功
 *   code == 1703 && errorCode == 0  设备控制受理
 *   其它                            失败，取 message
 */
class UJingApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) {

    // ── 业务码 ────────────────────────────────────────────────────────────
    companion object {
        const val BASE = "https://phoenix.ujing.online/api/v1/"

        const val CODE_LOGIN = "ZA"
        const val CODE_WASHER = "BA"
        const val CODE_WATER = "CA"
        const val CODE_SHOWER = "DA"
        const val CODE_DRYER = "FA"

        /**
         * 官方客户端版本号（请求头 x-app-version）。
         *
         * ★ 服务端会校验最低版本：2.4.14（原抓包版本）下单会被拒，
         *   返回「版本过低，请更新版本后重试」。这里对齐官方最新 2.4.21。
         */
        private const val APP_VERSION = "2.4.21"
        private const val WEEX_VERSION = "1.1.68"
        private const val MOBILE_BRAND = "HUAWEI"
        private const val MOBILE_MODEL = "HBN-AL00"
        private const val UA_OKHTTP = "okhttp/4.3.1"

        /**
         * 饮水机：不再写死设备。
         *
         * 以前这里是两台写死楼栋的固定机器，机器一换、楼一变就全废；
         * 现在两个槽位都由扫码绑定，这里只留一个空串表示「未绑定」。
         */
        val DEFAULT_WATER_CD = ""

        /** 吹风机机柜：不写死，扫码后由服务端返回 */
        const val DRYER_HUB = ""

        /** 默认服务主体（天津工业大学） */
        const val DEFAULT_SUBJECT_ID = 38057
    }

    // ── 结果封装 ──────────────────────────────────────────────────────────

    class ApiException(message: String, val code: Int) : Exception(message)

    data class Result(
        val code: Int,
        val message: String,
        val data: Any?,      // JSONObject / JSONArray / null
    ) {
        val ok: Boolean get() = code == 0
        val obj: JSONObject? get() = data as? JSONObject
        val arr: JSONArray? get() = data as? JSONArray
        /** 设备控制类接口的受理判定 */
        val accepted: Boolean
            get() = code == 0 || (code == 1703 && (obj?.optInt("errorCode", -1) ?: -1) == 0)
    }

    // ── 底层请求 ──────────────────────────────────────────────────────────

    private fun headers(appCode: String, token: String, h5: Boolean): Map<String, String> {
        val h = mutableMapOf(
            "x-app-code" to appCode,
            "x-app-version" to APP_VERSION,
        )
        if (h5) {
            h["Content-Type"] = "application/json; charset=utf-8"
        } else {
            h["x-mobile-brand"] = MOBILE_BRAND
            h["x-mobile-model"] = MOBILE_MODEL
            h["x-mobile-id"] = ""
            h["weex-version"] = WEEX_VERSION
            h["accept-encoding"] = "identity"
            h["User-Agent"] = UA_OKHTTP
        }
        if (token.isNotBlank()) h["Authorization"] = "Bearer $token"
        return h
    }

    private fun call(
        method: String,
        path: String,
        appCode: String,
        token: String = "",
        body: JSONObject? = null,
        h5: Boolean = false,
    ): Result {
        // H5 通道要在路径前插入业务码
        val full = if (h5) BASE + "CA/" + path.trimStart('/') else BASE + path.trimStart('/')
        val builder = Request.Builder().url(full)
        headers(appCode, token, h5).forEach { (k, v) -> builder.header(k, v) }

        if (method == "POST") {
            val json = (body ?: JSONObject()).toString()
            builder.post(json.toRequestBody("application/json".toMediaType()))
        }
        // GET 且带参数时，body 通过 query 拼接由调用方处理
        val req = builder.build()

        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            // ★ 有些接口（例如 orders/cancelOrder）成功时 body 是空的：
            //   以前一律抛「服务返回为空」，界面上就显示成失败。
            //   2xx + 空 body 按成功处理，只有非 2xx 才算错。
            if (text.isBlank()) {
                if (resp.code in 200..299) return Result(0, "", null)
                throw ApiException("服务返回为空（HTTP ${resp.code}）", resp.code)
            }
            val o = runCatching { JSONObject(text) }.getOrElse {
                // 有些接口成功时返回的不是 JSON（纯文本/HTML 片段）：
                // 2xx 就按成功处理，只有非 2xx 才当作错误。
                if (resp.code in 200..299) return Result(0, text.take(200), null)
                throw ApiException("服务返回格式异常（HTTP ${resp.code}）", resp.code)
            }
            val code = o.optInt("code", -1)
            val msg = o.optString("message", "")
            val data = o.opt("data")
            return Result(code, msg, data)
        }
    }

    private fun get(pathWithQuery: String, appCode: String, token: String, h5: Boolean = false) =
        call("GET", pathWithQuery, appCode, token, null, h5)

    private fun post(path: String, appCode: String, token: String, body: JSONObject, h5: Boolean = false) =
        call("POST", path, appCode, token, body, h5)

    // ── 登录 ──────────────────────────────────────────────────────────────

    /**
     * 发送短信验证码。
     *
     * ★ 真实路径是 /api/v1/v1/captcha（双 v1）。
     *   交接报告实测：/api/v1/captcha 返回 405（阿里云错误页）。
     *   sessionId/token/sig 传 AFS_SWITCH_OFF 是跳过阿里云一键登录风控的占位符。
     */
    fun sendCaptcha(mobile: String, voice: Boolean = false): Result {
        val type = if (voice) 3 else 1
        return get(
            "v1/captcha?mobile=$mobile&type=$type" +
                "&sessionId=AFS_SWITCH_OFF&token=AFS_SWITCH_OFF&sig=AFS_SWITCH_OFF",
            CODE_LOGIN, "",
        )
    }

    /** 登录，成功时 data 里含 token / nickName / mobile / serviceSubjectId / college。 */
    fun login(mobile: String, captcha: String): Result {
        val body = JSONObject().put("mobile", mobile).put("captcha", captcha)
        return post("login", CODE_LOGIN, "", body)
    }

    /** 登录态探测 */
    fun checkLogin(token: String): Result = get("captchaHasLogin", CODE_LOGIN, token)

    /** 用户信息 */
    fun userInfo(token: String): Result = get("users/", CODE_LOGIN, token)

    // ★ 这里原本还有一个 `fun balance(token: String)` 的旧版本：
    //     get("bill/user/balance", CODE_LOGIN, token)
    //   它不传 serviceSubjectId，服务端必定返回 1002 请求参数验证失败。
    //   ViewModel 里的 api.balance(token) 会优先命中这个不带默认参数的版本，
    //   导致 refreshBalance() 永远拿不到数据、余额一直显示旧值。
    //   已删除，只保留下面带 serviceSubjectId 的正确实现。

    // ── 饮用水（CA / H5 通道） ────────────────────────────────────────────

    /** 扫码后切换服务主体，返回 balance（分）、newServiceSubjectId、waterForceSmartCard 等。 */
    fun waterChangeSubject(token: String, cd: String, moduleId: String): Result =
        post(
            "water/serviceSubject/changeWithScan", CODE_WATER, token,
            JSONObject().put("cd", cd).put("moduleId", moduleId), h5 = true,
        )

    /** 创建饮水订单；deviceId 就是二维码里的 cd，不是另一张设备表。 */
    fun waterCreateOrder(
        token: String, deviceId: String, moduleId: String,
        subjectId: String, productNum: Int = 1,
    ): Result = post(
        "water/createWaterOrder", CODE_WATER, token,
        JSONObject()
            .put("deviceId", deviceId)
            .put("moduleId", moduleId)
            .put("serviceSubjectId", subjectId)
            .put("productNum", productNum),
        h5 = true,
    )

    /** 订单详情（轮询用）。orderStatus：50 完成 / 51 超时 / 53 取消。 */
    fun waterOrderDetail(token: String, orderId: String): Result = post(
        "water/waterOrderDetail", CODE_WATER, token,
        JSONObject().put("orderId", orderId).put("orderType", 0), h5 = true,
    )

    /**
     * 饮水订单列表。
     *
     * ★ 必须用 page/limit（pageNum/pageSize 会报 2040301）。
     * ★ 返回的 data 是顶层数组，不是对象。
     */
    fun waterOrderList(token: String, page: Int = 1, limit: Int = 20): Result = post(
        "water/waterOrderList", CODE_WATER, token,
        JSONObject().put("page", page).put("limit", limit), h5 = true,
    )

    /** 取水码：查询 / 设置 / 启停 */
    fun waterFixCodeGet(token: String, subjectId: Int): Result =
        get("water/fixCode?serviceSubjectId=$subjectId", CODE_WATER, token, h5 = true)

    fun waterFixCodeSet(token: String, subjectId: Int, keyword: String): Result = post(
        "water/fixCode", CODE_WATER, token,
        JSONObject().put("serviceSubjectId", subjectId).put("keyword", keyword), h5 = true,
    )

    fun waterFixCodeStatus(token: String, subjectId: Int, disable: Int): Result = post(
        "water/fixCodeStatus", CODE_WATER, token,
        JSONObject().put("serviceSubjectId", subjectId).put("disable", disable), h5 = true,
    )

    // ── 洗浴（DA / Weex 通道） ────────────────────────────────────────────

    /** 浴位实时状态：free / busy / fault */
    fun showerRealtime(token: String, storeId: String): Result =
        get("shower/store/realtime?storeId=$storeId", CODE_SHOWER, token)

    /** 门店列表，返回 latestStoreId + stores[] */
    fun showerStores(token: String, subjectId: Int): Result =
        get("shower/serviceSubject/store?serviceSubjectId=$subjectId", CODE_SHOWER, token)

    /**
     * 用户洗浴状态。
     * status 0/3 = 未激活；ttl 为剩余秒数；含 codeMinHours/codeDefaultHours/codeMaxHours。
     */
    fun showerUserStatus(token: String, subjectId: Int): Result =
        get("shower/user/status?serviceSubjectId=$subjectId", CODE_SHOWER, token)

    /** 查询用水码（8 位） */
    fun showerCodeGet(token: String, subjectId: Int): Result =
        get("shower/showerCode?serviceSubjectId=$subjectId", CODE_SHOWER, token)

    /** 设置用水码。★ 只传 6 位，服务端返回补齐 8 位。 */
    fun showerCodeCreate(token: String, subjectId: Int, code6: String): Result = post(
        "shower/showerCode/create", CODE_SHOWER, token,
        JSONObject().put("serviceSubjectId", subjectId).put("code", code6.take(6)),
    )

    fun showerCodeUpdate(token: String, subjectId: Int, code6: String): Result = post(
        "shower/showerCode/update", CODE_SHOWER, token,
        JSONObject().put("serviceSubjectId", subjectId).put("code", code6.take(6)),
    )

    /**
     * 激活用水码。
     *
     * ★ activateTime 单位是**秒**（3600 × 小时），不是分钟。
     * ★ 不能传 hours 字段，会报 2030301。
     * ★ force=1 表示余额充足时跳过余额对比弹窗。
     */
    fun showerActivate(
        token: String, subjectId: String, storeId: String,
        code8: String, hours: Int, force: Int = 1,
    ): Result = post(
        "shower/showerCode/activate", CODE_SHOWER, token,
        JSONObject()
            .put("serviceSubjectId", subjectId)
            .put("storeId", storeId)
            .put("code", code8)
            .put("activateTime", hours * 3600)
            .put("force", force),
    )

    /** 取消激活。★ 必须带 storeId，否则 2030301。 */
    fun showerCancel(token: String, subjectId: String, storeId: String, code8: String): Result = post(
        "shower/showerCode/cancel", CODE_SHOWER, token,
        JSONObject()
            .put("serviceSubjectId", subjectId)
            .put("storeId", storeId)
            .put("code", code8),
    )

    fun showerCodeOrderInfo(token: String, subjectId: Int, code8: String): Result = post(
        "shower/showerCode/orderInfo", CODE_SHOWER, token,
        JSONObject().put("serviceSubjectId", subjectId).put("code", code8),
    )

    /**
     * 洗浴订单列表。
     * ★ orderType 1=扫码 2=密码 3=其他，实测该账号数据全在 2，必须三个都查。
     * ★ 返回 data 是 {orders:[...]}。
     */
    fun showerOrders(token: String, orderType: Int, skip: Int = 0, limit: Int = 20): Result = post(
        "shower/order/list", CODE_SHOWER, token,
        JSONObject().put("orderType", orderType).put("skip", skip).put("limit", limit),
    )

    // ── 吹风机（FA / Weex 通道） ──────────────────────────────────────────

    /** 机柜下的全部子设备（这是拿到左右两台的唯一入口）。 */
    fun dryerDevices(token: String, hubId: String = ""): Result =
        get("controlBox/devices/$hubId/info", CODE_DRYER, token)

    /**
     * 吹风机扫码。
     *
     * ★ 二维码内容是 URL，必须整条传：
     *     http://q.ujing.com.cn/6d/index.html?cd=<设备码>
     *   只传 cd 值会报 1002 请求参数验证失败。
     *
     * 返回 data.{deviceId, createOrderEnabled, status, reason}：
     *   deviceId           真实的机柜 hubDeviceId（32 位）
     *   createOrderEnabled 唯一判定字段 —— 官方 home.js 就只看它
     *   reason             createOrderEnabled=false 时给用户看的原因原文
     */
    fun dryerScan(token: String, qrCode: String): Result = post(
        "controlBox/devices/scan", CODE_DRYER, token,
        JSONObject().put("qrCode", qrCode),
    )

    /** 子设备实时状态：status 1=空闲 3=使用中 */
    fun dryerStatus(token: String, subDeviceId: String): Result =
        get("controlBox/devices/$subDeviceId/status", CODE_DRYER, token)

    /**
     * 吹风机下单。
     *
     * 官方 placeOrder.js 的真实请求体：
     *   {hubDeviceId, subDeviceId, hubDeviceModelId:1, hubPriceTagId}
     * 只传 deviceId 会返回 1002 请求参数验证失败。
     *
     * @param priceTagId 档位 id（来自 dryerModels 的 workModels[].id）
     */
    fun dryerCreateOrder(
        token: String,
        subDeviceId: String,
        hubDeviceId: String = "",
        priceTagId: Int = 0,
        hubDeviceModelId: Int = 1,
    ): Result = post(
        "controlBox/orders/create", CODE_DRYER, token,
        JSONObject()
            .put("hubDeviceId", hubDeviceId)
            .put("subDeviceId", subDeviceId)
            .put("hubDeviceModelId", hubDeviceModelId)
            .put("hubPriceTagId", priceTagId),
    )

    /** 档位与门店：data.{device, store, workModelId, workModels[]}。 */
    fun dryerModels(token: String, subDeviceId: String): Result =
        get("controlBox/devices/$subDeviceId/model", CODE_DRYER, token)

    /**
     * 取要写入蓝牙的指令帧。
     *
     * 这是吹风机 BLE 的核心 —— 指令内容不由客户端构造，由服务端下发。
     * 官方 bleTest.js 的做法：
     *   {type: "queryOrderStatus" | "queryDeviceStatus" | "startWash",
     *    macAddress: <机柜 MAC>, deviceIndex: 1|2}
     * 返回的帧数组由客户端组包后逐条写入 APP_DEVICE_DATA。
     *
     * ★ 实测该接口在设备未连接时会返回 {"data": null}，
     *   必须先把 BLE 连上（完成握手）再来取帧。
     */
    fun dryerCommandFrames(
        token: String,
        type: String,
        macAddress: String,
        deviceIndex: Int,
    ): Result = post(
        "controlBox/devices/commandInfoByType", CODE_DRYER, token,
        JSONObject()
            .put("type", type)
            .put("macAddress", macAddress)
            .put("deviceIndex", deviceIndex),
    )

    /** 吹风机订单的支付参数（channel=alipay 拿 orderInfo）。 */
    fun dryerPayArgs(
        token: String,
        orderId: String,
        channel: String = "alipay",
    ): Result = get(
        "payment/arguments?channel=$channel&orderId=$orderId&couponId=" +
            "&isUseRedPacket=false&redPacketId=0&alipayF2FNoAds=false" +
            "&branchType=0&jumpToAliMini=false&payVersion=1",
        CODE_DRYER, token,
    )

    /**
     * 启动吹风机（取 BLE 指令帧）。
     *
     * ★ 这是独立接口，不是 commandInfoByType。
     * ★ orderId 必填，缺了报 'StartWashSchema.OrderId' required。
     * ★ 只有在 BLE 已连上机柜、握手完成时才返回真实指令；
     *   否则返回 {"code":0,"data":{"orderCommand":{"data":null},"washCommand":{"data":null}}}
     */
    fun dryerStartWash(
        token: String,
        macAddress: String,
        deviceIndex: Int,
        orderId: String,
    ): Result = post(
        "controlBox/devices/startWash", CODE_DRYER, token,
        JSONObject()
            .put("macAddress", macAddress)
            .put("deviceIndex", deviceIndex)
            .put("orderId", orderId),
    )

    /**
     * 上报蓝牙数据包给服务端（对应官方 hairdryerBleReport）。
     *
     * ── 为什么这一步是必须的 ──────────────────────────────────────────
     * 官方 bleTest.js 里，设备回包后的处理顺序是：
     *
     *     K(O)                    // ① POST controlBox/devices/dataReport
     *     createAckFrame(O)       // ② 组 ACK
     *     C(device, ack)          // ③ 把 ACK 写回设备
     *
     * 也就是说：**先把收到的包上报，再回 ACK**。
     * 服务端收到 dataReport 才知道「设备真的应答了」，
     * 之后 startWash 才会返回非空的 orderCommand / washCommand。
     *
     * Tgu 之前只发了查询指令、回了 ACK，但从没调过 dataReport，
     * 所以服务端认为设备没响应，startWash 一直返回 data:null，
     * 表现就是「付了钱、连上了、但吹风机不启动」。
     *
     * @param packages 已收齐的分包，字段名必须用官方的
     *                 packagePayload / packagePayloadLen / packageSerialNum
     */
    fun dryerDataReport(
        token: String,
        macAddress: String,
        packages: List<JSONObject>,
    ): Result = post(
        "controlBox/devices/dataReport", CODE_DRYER, token,
        JSONObject()
            .put("macAddress", macAddress)
            .put("reportData", JSONArray(packages)),
    )

    /**
     * 取吹风机运行中的订单（用于判断付款后设备是否已接单）。
     */
    fun dryerRunningOrders(token: String): Result =
        get("controlBox/orders/running", CODE_DRYER, token)

    /**
     * 支付成功后取 BLE 启动帧。
     *
     * 官方在付款完成后调 commandInfoByType，服务端才下发控制帧。
     * 未支付时会返回 {"data":null}。
     */
    fun dryerStartFrames(
        token: String,
        macAddress: String,
        deviceIndex: Int,
    ): Result = post(
        "controlBox/devices/commandInfoByType", CODE_DRYER, token,
        JSONObject()
            .put("type", "startWash")
            .put("macAddress", macAddress)
            .put("deviceIndex", deviceIndex),
    )
    fun dryerBleReport(token: String, macAddress: String, frames: List<String>): Result {
        val arr = org.json.JSONArray()
        frames.forEachIndexed { i, hex ->
            arr.put(
                JSONObject()
                    .put("packagePayload", hex)
                    .put("packagePayloadLen", hex.length / 2)
                    .put("packageSerialNum", i + 1),
            )
        }
        return post(
            "controlBox/devices/dataReport", CODE_DRYER, token,
            JSONObject().put("macAddress", macAddress).put("reportData", arr),
        )
    }
    fun dryerHistory(token: String): Result = get("controlBox/orders/history", CODE_DRYER, token)

    fun dryerOrderDetail(token: String, orderId: String): Result =
        get("controlBox/orders/$orderId/detail", CODE_DRYER, token)

    // ── 洗衣机订单历史（BA / Weex 通道） ─────────────────────────────────

    /**
     * 洗衣机/烘干机订单历史。
     * ★ 实测该账号 data 恒为 []，接口本身返回 code 0，
     *   所以订单页要把空数组当正常状态，不能报错。
     */
    fun washerHistory(token: String): Result = get("orders/history", CODE_WASHER, token)

    // ── 店铺小票（充值）· 全局接口，五个业务共用 ─────────────────────────────
    //
    // 官方 H5 里这一组叫「店铺小票」：buyticket.js 选档 → cashierNew.js 收银 →
    // payStatus.js 轮询。对应原生端点：
    //   GET  app/bill/recharge/itemV2   → 档位列表（单位【分】）
    //   POST bill/recharge/create       → 下单，返回支付参数
    //   GET  bill/rechargeOrder/lastStatus → 轮询支付结果
    //   GET  bill/user/balance?serviceSubjectId=  → 余额（单位【分】）
    //
    // ★ 余额接口的 query 名是 serviceSubjectId，不是 subjectId；
    //   漏了直接返回 1002 请求参数验证失败。

    /** 小票档位：data.list[].{id, price(分), giftAmount(分)}。 */
    fun rechargeItems(token: String): Result =
        get("app/bill/recharge/itemV2", CODE_WASHER, token)

    /** 账户余额：data.{rechargeBalance, giftBalance, channelBalance}，全部单位【分】。 */
    fun balance(token: String, subjectId: Int = DEFAULT_SUBJECT_ID): Result =
        get("bill/user/balance?serviceSubjectId=$subjectId", CODE_WASHER, token)

    /**
     * 支付渠道。
     *
     * ★ 一定要带上 orderId / serviceSubjectId / deviceId：
     *   官方收银台是「按这一单」拉渠道的，不带就是一份泛化列表，
     *   默认渠道和 branchType 都可能不对（我们之前因此拿到 alipays:// 而不是订单串）。
     */
    fun payMethods(
        token: String,
        orderId: String = "",
        serviceSubjectId: Int = -1,
        deviceId: String = "",
    ): Result {
        val q = buildString {
            append("payment/methods")
            val parts = mutableListOf<String>()
            if (orderId.isNotBlank()) parts += "orderId=$orderId"
            if (serviceSubjectId > 0) parts += "serviceSubjectId=$serviceSubjectId"
            if (deviceId.isNotBlank()) parts += "deviceId=$deviceId"
            if (parts.isNotEmpty()) append("?").append(parts.joinToString("&"))
        }
        return get(q, CODE_WASHER, token)
    }

    /**
     * 购买店铺小票。
     *
     * @param itemId 档位 id（来自 rechargeItems）
     * @param payChannel 支付渠道，默认 alipayF2F（支付宝当面付）
     */
    /**
     * 购买店铺小票。
     *
     * 真实请求体来自 water/buyticket.js 的 goPay()：
     *   {serviceSubjectId, totalFee, channel, redPacketId, branchType, payVersion}
     *
     * ★ totalFee 单位是【分】，档位接口的 price 直接透传。
     * ★ 字段是 channel / totalFee，不是 payChannel / itemId。
     *
     * 各渠道 payInfo 实测：
     *   alipay    → {orderInfo} 完整 alipay.trade.app.pay 签名串（可用支付宝 SDK 拉起）
     *   unionPay  → {code:"01", mode:"00", tn:"<交易号>"}
     *   dyPay     → {appid, partnerid, prepayid, noncestr, package, sign}
     *   wechatPay → {appid, partnerid, prepayid, noncestr, package, sign}
     *   abcPay    → {tokenID}
     *   cmbPayH5  → {appId, cmbH5Url, requestData}
     *
     * ★ 注意 alipayF2F 是「当面付」，服务端没配商户会直接报
     *   1000 请求支付渠道异常；App 支付要用 alipay。
     */
    fun rechargeCreate(
        token: String,
        totalFeeFen: Int,
        channel: String,
        subjectId: Int = DEFAULT_SUBJECT_ID,
        redPacketId: Int = 0,
        branchType: Int = 0,
        payVersion: Int = 1,
    ): Result = post(
        "bill/recharge/create", CODE_WASHER, token,
        JSONObject()
            .put("serviceSubjectId", subjectId)
            .put("totalFee", totalFeeFen)
            .put("channel", channel)
            .put("redPacketId", redPacketId)
            .put("branchType", branchType)
            .put("payVersion", payVersion),
    )

    /** 最近一笔充值单的支付状态。data.status: 2 表示已支付。 */
    fun rechargeLastStatus(token: String): Result =
        get("bill/rechargeOrder/lastStatus", CODE_WASHER, token)

    /**
     * 充值（店铺小票）账单列表。
     *
     * ★ 三个必须参数：skip / limit / serviceSubjectId，缺一个报 1002。
     * ★ 返回 data 是顶层数组（不是 {list:[]}）。
     * ★ 时间字段是 `CreatedAt`（首字母大写，非驼峰），值是 ISO UTC。
     *
     * 字段实测：
     *   totalFee             面额（分）
     *   actualIncome         实收（分，扣过优惠；支付宝 2 元档实测 199）
     *   giftAmount           赠送（分）
     *   payFlag              2 = 已支付
     *   rechargeChannelName  渠道中文，例如「购票（支付宝）」
     *   orderNo              订单号
     */
    fun rechargeList(
        token: String,
        subjectId: Int = DEFAULT_SUBJECT_ID,
        skip: Int = 0,
        limit: Int = 20,
    ): Result = post(
        "app/bill/recharge/list", CODE_WASHER, token,
        JSONObject()
            .put("skip", skip)
            .put("limit", limit)
            .put("serviceSubjectId", subjectId),
    )

    // ── 洗衣机（BA / Weex 通道） ──────────────────────────────────────────

    /** 扫码：data.result 含 deviceId / deviceTypeId / createOrderEnabled / reason / status */
    fun washerScan(token: String, qrCode: String): Result = post(
        "devices/scanWasherCode", CODE_WASHER, token,
        JSONObject().put("qrCode", qrCode),
    )

    /** 套餐信息：data.deviceWashModel[] */
    fun washerPrograms(token: String, deviceId: String): Result =
        get("app/washer/devices/program/info?deviceId=$deviceId", CODE_WASHER, token)

    /**
     * 洗衣机下单。
     * type 1=洗衣机 2=烘干机；additionParams/additionDevices 的 key 直接作为字段名。
     */
    fun washerCreateOrder(token: String, body: JSONObject): Result =
        post("orders/create", CODE_WASHER, token, body)

    /** 进行中订单：data 可能是数组或 {list/rows/records/orders}，调用方需兜底。 */
    fun washerRunning(token: String): Result = get("orders/running", CODE_WASHER, token)

    fun washerControl(token: String, orderId: String, action: String): Result =
        get("orders/$orderId/control/$action", CODE_WASHER, token)

    // ── 附近洗衣房（官方 H5 里叫 store） ──────────────────────────────────
    //
    //   路径来自 assets/washer/searchStore.js 与 reservation.js：
    //     附近列表   stores/near
    //     店铺详情   app/washer/store/info?storeId=
    //     套餐+加购  app/washer/devices/program/info?storeId=&deviceTypeId=
    //     空闲/等待  devices/reserve?storeId=&deviceTypeId=
    //     下单       orders/create
    //
    //   ★ stores/near 的经度参数名是官方拼错的 `lont`（不是 lng/lon），
    //     少了它服务端当没定位，直接回空 storeList。
    //   ★ 参数 scope 单位是米，官方页面固定 2000。

    /** 附近店铺：data.storeList[].{id,name,distance,storeInfo[],serviceSubject{name}} */
    fun nearStores(
        token: String,
        lat: Double,
        lont: Double,
        page: Int = 1,
        size: Int = 20,
        scope: Int = 2000,
        /** 关键字：官方 searchStore 的搜索框就是这个参数，按店名模糊匹配 */
        keyword: String = "",
    ): Result {
        val kw = if (keyword.isBlank()) "" else "&keyword=" + java.net.URLEncoder.encode(keyword, "UTF-8")
        return get(
            "stores/near?lat=$lat&lont=$lont&page=$page&size=$size&scope=$scope&mode=BA$kw",
            CODE_WASHER, token,
        )
    }

    /** 店铺详情：data.deviceTags[].{deviceTypeId,deviceTypeName,totalNum,idleNum}、notification.content */
    fun washerStoreInfo(token: String, storeId: String): Result =
        get("app/washer/store/info?storeId=$storeId", CODE_WASHER, token)

    /** 按店铺取套餐：data.deviceWashModel[].{workModelId,workModelName,time,basePrice,tags,additionDevices} */
    fun washerProgramsByStore(token: String, storeId: String, deviceTypeId: Int): Result =
        get("app/washer/devices/program/info?storeId=$storeId&deviceTypeId=$deviceTypeId", CODE_WASHER, token)

    /** 店铺空闲与等待：data.devices[].device.{free,total,waitTime} */
    fun washerReserve(token: String, storeId: String, deviceTypeId: Int): Result =
        get("devices/reserve?storeId=$storeId&deviceTypeId=$deviceTypeId", CODE_WASHER, token)

    // ── 订单：详情 / 进度 / 控制 / 支付 / 取消（路径取自 orderDetail.js） ──

    /** 订单详情：orders/{orderId}/detail */
    fun washerOrderDetail(token: String, orderId: String): Result =
        get("orders/$orderId/detail", CODE_WASHER, token)

    /**
     * 最近一台在跑的机器（Quickwindow 那张卡的数据源）。
     * data.{orderId,status,statusRemark,remainTime,payFlag,workModel,deviceNo,storeName,deviceTypeName}
     * 没有在跑的订单时，字段全空/为 0，不是 null。
     */
    fun washerLastRunning(token: String): Result =
        get("home/order/lastRunning", CODE_WASHER, token)

    /**
     * 下单后的支付参数。washer 走 payment/arguments（POST）。
     * 返回 data.payInfo.orderInfo = alipay.trade.app.pay 签名串。
     */
    fun washerPayArgs(
        token: String,
        orderId: String,
        channel: String = "alipay",
        payVersion: Int = 1,
        branchType: Int = 0,
        /** 已签约渠道才带 1：带上才可能触发服务端免密直付 */
        chooseSign: Int = 0,
        jumpToAliMini: Boolean = false,
    ): Result {
        val q = buildString {
            append("payment/arguments?channel=").append(channel)
            append("&orderId=").append(orderId)
            append("&payVersion=").append(payVersion)
            append("&couponId=&isUseRedPacket=false&redPacketId=0")
            append("&alipayF2FNoAds=false")
            append("&branchType=").append(branchType)
            append("&jumpToAliMini=").append(jumpToAliMini)
            if (chooseSign > 0) append("&chooseSign=").append(chooseSign)
        }
        return get(q, CODE_WASHER, token)
    }

    /** 支付成功后向服务端回执：GET payment/{orderId}/payStatus?channel= */
    fun payStatusCommon(token: String, orderId: String, channel: String): Result =
        get("payment/$orderId/payStatus?channel=$channel", CODE_WASHER, token)

    /** 轮询支付结果：data.status == "3" 表示成功 */
    fun lastPayStatus(token: String, orderId: String): Result =
        get("app/payment/$orderId/lastPayStatus", CODE_WASHER, token)

    /**
     * 取消订单。
     *
     * ★ 路径是 `orders/{orderId}/cancel`，不是 `orders/cancelOrder`。
     *   weex 包里两个都出现过：`cancelOrderReq`（老路径，服务端 404）
     *   和 `cancelOrder`（订单详情页实际调用的那个），用后者。
     */
    fun washerCancelOrder(token: String, orderId: String): Result = post(
        "orders/$orderId/cancel", CODE_WASHER, token,
        JSONObject().put("orderId", orderId),
    )

    /**
     * 取消吹风订单。
     *
     * ★ 端点与洗衣机同一个：`orders/{orderId}/cancel`，只是 x-app-code 用 FA。
     *   实测（2026-12-09）：FA 与 BA 对该端点的响应逐字节相同，属同一路由。
     * ★ orderId 在服务端是 int32：protojson 接受 JSON 字符串，但要求
     *   纯十进制、无前导零、且在 [-2147483648, 2147483647] 内，否则 400 CODEC。
     *   这里先做范围与格式校验，超范围直接给出明确错误，不让它变成莫名的 CODEC。
     */
    fun dryerCancelOrder(token: String, orderId: String): Result {
        val id = orderId.trim()
        val n = id.toLongOrNull()
            ?: throw ApiException("订单号格式异常：$id", -1)
        if (n < Int.MIN_VALUE.toLong() || n > Int.MAX_VALUE.toLong()) {
            throw ApiException("订单号超出服务端范围（$id），无法取消", -1)
        }
        // 规范化：Long -> String 天然无前导零（"0123" -> "123"）。
        // 服务端 protojson 遇到前导零直接 400 CODEC，所以必须在这里抹掉。
        val canon = n.toString()
        return post("orders/$canon/cancel", CODE_DRYER, token, JSONObject().put("orderId", canon))
    }
}
