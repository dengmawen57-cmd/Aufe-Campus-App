package cn.aufe.campus.ujing.data.ujing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 取一次「现在」的位置，并带回精度。
 *
 * 之前的坑：`getCurrentLocation` 在室内经常直接把系统里那份 GNSS 缓存点返回
 * （实测有 19 小时前的点），于是人在东苑、列表还是西苑。
 *
 * 现在改成：订阅一小段定位更新，只认 30 秒内的新点；拿不到就用 8 秒内的最优点，
 * 再不行才回落到最近已知点 —— 并把「这点有多旧、精度多少」一起交给界面判断。
 */
object LocationProbe {

    data class Fix(
        val latitude: Double,
        val longitude: Double,
        /** 这个点距今多久（毫秒） */
        val ageMs: Long,
        /** 水平精度（米）；未知给 -1 */
        val accuracyM: Float,
    )

    private const val ACCEPT_AGE_MS = 30_000L
    private const val WAIT_MS = 12_000L

    suspend fun fix(ctx: Context): Fix? {
        if (!hasPermission(ctx)) return null

        // ① 先用 Google 融合定位：室内靠 WiFi/基站融合，几十米内就能收敛，
        //    官方 App 能给出 0.05km 靠的就是这类融合点。
        val fused = runCatching { fusedFix(ctx) }.getOrNull()
        if (fused != null) {
            val f = fused.toFix()
            // 融合点太旧就当没拿到，继续往下试系统定位
            if (f.ageMs <= 60_000L) return f
        }

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val fresh = awaitFresh(lm)
        if (fresh != null) return fresh.toFix()

        val last = lastKnown(lm) ?: return null
        return last.toFix()
    }

    fun hasFinePermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasPermission(ctx: Context): Boolean =
        hasFinePermission(ctx) ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Google 融合定位：15 秒内要高精度点 */
    private suspend fun fusedFix(ctx: Context): Location? = withTimeoutOrNull(15_000) {
        kotlinx.coroutines.suspendCancellableCoroutine<Location?> { cont ->
            val client = com.google.android.gms.location.LocationServices
                .getFusedLocationProviderClient(ctx)
            val cts = com.google.android.gms.tasks.CancellationTokenSource()
            cont.invokeOnCancellation { runCatching { cts.cancel() } }
            runCatching {
                client.getCurrentLocation(
                    com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY,
                    cts.token,
                )
                    .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }.onFailure { if (cont.isActive) cont.resume(null) }
        }
    }

    private fun Location.toFix() = Fix(
        latitude = latitude,
        longitude = longitude,
        ageMs = (System.currentTimeMillis() - time).coerceAtLeast(0),
        accuracyM = if (hasAccuracy()) accuracy else -1f,
    )

    /** 订阅几秒定位更新：优先 30 秒内的点，否则取这段时间里精度最好的那个 */
    private suspend fun awaitFresh(lm: LocationManager): Location? {
        val done = CompletableDeferred<Location?>()
        var best: Location? = null

        val listener = LocationListener { loc ->
            val age = (System.currentTimeMillis() - loc.time).coerceAtLeast(0)
            if (age <= ACCEPT_AGE_MS) {
                done.complete(loc)
            } else if (best == null || loc.accuracy < best!!.accuracy) {
                best = loc
            }
        }

        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) return null

        providers.forEach { p ->
            runCatching { lm.requestLocationUpdates(p, 1_000L, 0f, listener, Looper.getMainLooper()) }
        }
        val got = withTimeoutOrNull(WAIT_MS) { done.await() }
        runCatching { lm.removeUpdates(listener) }
        return got ?: best
    }

    private fun lastKnown(lm: LocationManager): Location? {
        var best: Location? = null
        listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).forEach { p ->
            val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: return@forEach
            if (best == null || l.time > best!!.time) best = l
        }
        return best
    }
}
