package cn.aufe.campus.ujing.data.ujing

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val Context.ujingDataStore by preferencesDataStore(name = "ujing_account")

/**
 * U净 登录态与常用信息。
 *
 * 单独用一个 DataStore 文件（ujing_account），与教务、学习通的凭据互不干扰：
 * U净 是消费类账号，与学号体系无关，混在一起会在退出登录时误清。
 */
class UJingStore(private val context: Context) {

    /**
     * 收藏的洗衣房（只存 storeId）。
     *
     * 存在 files/ujing_washer_favs.json：和登录态分开，
     * 退出登录不该把收藏一起清掉。
     */
    private val favFile get() = File(context.applicationContext.filesDir, "ujing_washer_favs.json")
    private val favJson = Json { ignoreUnknownKeys = true }

    fun favs(): Set<String> = runCatching {
        if (!favFile.exists()) emptySet()
        else favJson.decodeFromString<List<String>>(favFile.readText()).toSet()
    }.getOrDefault(emptySet())

    fun saveFavs(ids: Set<String>) {
        runCatching { favFile.writeText(favJson.encodeToString(ids.toList())) }
    }

    /**
     * 洗衣房列表缓存（原始 JSON 字符串）。
     *
     * 存在 files/ujing_washer_stores.json：结构由 ViewModel 决定，
     * 这里只做读写，不解析 —— 门店接口字段一改，不用两边同步改。
     */
    private val storesFile get() = File(context.applicationContext.filesDir, "ujing_washer_stores.json")

    fun storesCacheRaw(): String = runCatching {
        if (storesFile.exists()) storesFile.readText() else ""
    }.getOrDefault("")

    fun saveStoresCacheRaw(raw: String) {
        runCatching { storesFile.writeText(raw) }
    }

    /**
     * 扫码绑定洗衣机时自动记住的洗衣房（本地持久化）。
     *
     * 和自动拉取的缓存分开放：刷新缓存/换定位都不会把用户扫出来的店冲掉。
     */
    private val myStoresFile get() = File(context.applicationContext.filesDir, "ujing_washer_mystores.json")

    fun myStoresRaw(): String = runCatching {
        if (myStoresFile.exists()) myStoresFile.readText() else ""
    }.getOrDefault("")

    fun saveMyStoresRaw(raw: String) {
        runCatching { myStoresFile.writeText(raw) }
    }

    /** 取一次当前定位；没有权限或定位失败返回 null */
    suspend fun locateFix(): LocationProbe.Fix? =
        runCatching { LocationProbe.fix(context.applicationContext) }.getOrNull()

    /**
     * 本地绑定关系：饮水两格、选中的浴室、吹风机柜。
     *
     * 和收藏放一起（files/），结构由 ViewModel 决定，这里只做读写 ——
     * 用户换设备/重装后这些绑定没有意义，所以也不进备份。
     */
    private val devicesFile get() = File(context.applicationContext.filesDir, "ujing_devices.json")

    fun devicesJson(): String = runCatching {
        if (devicesFile.exists()) devicesFile.readText() else ""
    }.getOrDefault("")

    fun saveDevicesJson(raw: String) {
        runCatching { devicesFile.writeText(raw) }
    }

    data class Account(
        val token: String = "",
        val mobile: String = "",
        val nick: String = "",
        val userId: Long = 0L,
        val serviceSubjectId: Int = UJingApi.DEFAULT_SUBJECT_ID,
        val college: String = "",
        val loginAt: Long = 0L,
        /** 余额（分）。-1 表示未知/未拉取 */
        val balanceFen: Long = -1L,
        val balanceAt: Long = 0L,
    ) {
        val loggedIn: Boolean get() = token.isNotBlank()
    }

    val account: Flow<Account> = context.ujingDataStore.data.map { p ->
        Account(
            token = p[Keys.token].orEmpty(),
            mobile = p[Keys.mobile].orEmpty(),
            nick = p[Keys.nick].orEmpty(),
            userId = p[Keys.userId] ?: 0L,
            serviceSubjectId = p[Keys.subjectId] ?: UJingApi.DEFAULT_SUBJECT_ID,
            college = p[Keys.college].orEmpty(),
            loginAt = p[Keys.loginAt] ?: 0L,
            balanceFen = p[Keys.balanceFen] ?: -1L,
            balanceAt = p[Keys.balanceAt] ?: 0L,
        )
    }

    suspend fun current(): Account = account.first()

    suspend fun saveLogin(
        token: String,
        mobile: String,
        nick: String,
        userId: Long,
        serviceSubjectId: Int,
        college: String,
    ) {
        context.ujingDataStore.edit { p ->
            p[Keys.token] = token
            p[Keys.mobile] = mobile
            p[Keys.nick] = nick
            p[Keys.userId] = userId
            p[Keys.subjectId] = serviceSubjectId
            p[Keys.college] = college
            p[Keys.loginAt] = System.currentTimeMillis()
        }
    }

    suspend fun saveBalance(fen: Long) {
        context.ujingDataStore.edit { p ->
            p[Keys.balanceFen] = fen
            p[Keys.balanceAt] = System.currentTimeMillis()
        }
    }

    /** 退出登录：清 token 与余额，保留手机号方便下次登录 */
    suspend fun logout() {
        context.ujingDataStore.edit { p ->
            p.remove(Keys.token)
            p.remove(Keys.balanceFen)
            p.remove(Keys.balanceAt)
            p.remove(Keys.loginAt)
        }
    }

    private object Keys {
        val token = stringPreferencesKey("token")
        val mobile = stringPreferencesKey("mobile")
        val nick = stringPreferencesKey("nick")
        val userId = longPreferencesKey("userId")
        val subjectId = intPreferencesKey("serviceSubjectId")
        val college = stringPreferencesKey("college")
        val loginAt = longPreferencesKey("loginAt")
        val balanceFen = longPreferencesKey("balanceFen")
        val balanceAt = longPreferencesKey("balanceAt")
    }
}
