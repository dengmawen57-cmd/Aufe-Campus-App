package cn.aufe.campus.data.model

/**
 * 统一的接口返回壳：成功带 data，失败带一句能直接显示的话。
 *
 * 搬自 LoveACE 的同名类型，字段含义保持一致 —— 一站式那批 ViewModel
 * 全是按这个结构写的，改了就要动 1000 行。
 */
data class UniResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String = "",
    val error: String? = null,
    val retryable: Boolean = false,
) {
    companion object {
        fun <T> success(data: T, message: String = "操作成功") =
            UniResponse(success = true, data = data, message = message)

        fun <T> failure(error: String, message: String = "操作失败", retryable: Boolean = false) =
            UniResponse<T>(success = false, message = message, error = error, retryable = retryable)
    }
}
