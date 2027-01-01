package cn.aufe.campus.ui.onestop

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.aufe.campus.data.api.PortalService
import cn.aufe.campus.data.api.loadLostFoundNewForm
import cn.aufe.campus.data.api.lostFoundDetail
import cn.aufe.campus.data.api.lostFoundSearch
import cn.aufe.campus.data.api.submitLostFound
import cn.aufe.campus.data.api.uploadLostFoundAttachment
import cn.aufe.campus.data.model.LostFoundCounts
import cn.aufe.campus.data.model.LostFoundDetail
import cn.aufe.campus.data.model.LostFoundFormSession
import cn.aufe.campus.data.model.LostFoundRow
import cn.aufe.campus.data.model.LostFoundType
import cn.aufe.campus.data.model.OneStopOperationResult
import cn.aufe.campus.data.model.OneStopUploadedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 失物招领页内的两个子页：查询列表 / 登记发布 */
enum class LostFoundPane(val label: String) {
    QUERY("失物招领查询"),
    PUBLISH("失物招领登记"),
}

sealed class LostFoundUploadStatus {
    data object Uploading : LostFoundUploadStatus()
    data class Uploaded(val file: OneStopUploadedFile) : LostFoundUploadStatus()
    data class Failed(val message: String) : LostFoundUploadStatus()
}

data class LostFoundAttachmentItem(
    val localId: String,
    val fileName: String,
    val mimeType: String,
    val localUri: Uri?,
    val status: LostFoundUploadStatus,
) {
    val uploadedFileId: String?
        get() = (status as? LostFoundUploadStatus.Uploaded)?.file?.fileId
}

data class LostFoundUiState(
    val pane: LostFoundPane = LostFoundPane.QUERY,

    // ── 查询列表 ──
    val rows: List<LostFoundRow> = emptyList(),
    val total: Int = 0,
    val counts: LostFoundCounts? = null,
    val dataKey: String? = null,
    val page: Int = 0,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val loadMoreError: String? = null,
    val selectedRow: LostFoundRow? = null,
    val detail: LostFoundDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,

    // ── 登记表单 ──
    val formSession: LostFoundFormSession? = null,
    val formLoading: Boolean = false,
    val formError: String? = null,
    val type: LostFoundType = LostFoundType.LOST,
    val item: String = "",
    val place: String = "",
    val date: String = "",
    val attachments: List<LostFoundAttachmentItem> = emptyList(),
    val submitting: Boolean = false,
    val submittedRequestId: String? = null,
    val formMessage: String? = null,
) {
    val uploadedAttachmentIds: List<String>
        get() = attachments.mapNotNull { it.uploadedFileId }
    val uploadingAttachmentCount: Int
        get() = attachments.count { it.status is LostFoundUploadStatus.Uploading }
    val canSubmit: Boolean
        get() = formSession != null && !formLoading && !submitting &&
            uploadingAttachmentCount == 0 && item.isNotBlank() && date.isNotBlank()
    val hasMore: Boolean
        get() = rows.size < total
}

/** 失物招领：查询（customid=86509）+ 登记（workflowid=128027） */
class LostFoundViewModel : ViewModel() {

    private val _ui = MutableStateFlow(LostFoundUiState())
    val ui: StateFlow<LostFoundUiState> = _ui.asStateFlow()

    private var service: PortalService? = null
    private var boundUserId: String = ""

    fun bind(service: PortalService, userId: String) {
        if (this.service === service && boundUserId == userId) return
        this.service = service
        boundUserId = userId
    }

    /** 进入失物招领页时调用：首次加载列表与登记表单 */
    fun ensureLoaded() {
        val s = _ui.value
        if (!s.loaded && !s.loading) loadFirst()
        if (s.formSession == null && !s.formLoading && s.formError == null && s.submittedRequestId == null) loadForm()
    }

    fun selectPane(pane: LostFoundPane) {
        _ui.update { it.copy(pane = pane) }
    }

    /** 顶部刷新按当前子页处理 */
    fun refresh() {
        when (_ui.value.pane) {
            LostFoundPane.QUERY -> loadFirst()
            LostFoundPane.PUBLISH -> if (_ui.value.submittedRequestId != null) resetForm() else loadForm()
        }
    }

    // ==================== 查询列表 ====================

    fun loadFirst() {
        val svc = service ?: return
        if (_ui.value.loading) return
        _ui.update { it.copy(loading = true, error = null, loadMoreError = null) }
        viewModelScope.launch {
            val res = svc.lostFoundSearch(page = 1)
            val data = res.data
            if (!res.success || data == null) {
                _ui.update { it.copy(loading = false, error = res.error ?: "加载失物招领列表失败") }
                return@launch
            }
            _ui.update {
                it.copy(
                    loading = false,
                    loaded = true,
                    rows = data.rows,
                    total = data.total,
                    counts = data.counts ?: it.counts,
                    dataKey = data.dataKey,
                    page = 1,
                    error = null,
                    loadMoreError = null,
                )
            }
        }
    }

    fun loadMore() {
        val svc = service ?: return
        val cur = _ui.value
        if (cur.loading || cur.loadingMore || cur.rows.size >= cur.total) return
        _ui.update { it.copy(loadingMore = true, loadMoreError = null) }
        viewModelScope.launch {
            val next = cur.page + 1
            val res = svc.lostFoundSearch(page = next, existingDataKey = cur.dataKey)
            val data = res.data
            if (!res.success || data == null) {
                _ui.update { it.copy(loadingMore = false, loadMoreError = res.error ?: "加载更多失败") }
                return@launch
            }
            _ui.update { state ->
                val seen = state.rows.map { it.id }.toSet()
                state.copy(
                    loadingMore = false,
                    rows = state.rows + data.rows.filterNot { it.id in seen },
                    total = maxOf(state.total, data.total),
                    page = next,
                )
            }
        }
    }

    fun openDetail(row: LostFoundRow) {
        val svc = service ?: return
        _ui.update { it.copy(selectedRow = row, detail = null, detailError = null, detailLoading = true) }
        viewModelScope.launch {
            val res = svc.lostFoundDetail(row.id)
            val data = res.data
            _ui.update { state ->
                if (state.selectedRow?.id != row.id) state
                else if (!res.success || data == null) {
                    state.copy(detailLoading = false, detailError = res.error ?: "加载失物招领详情失败")
                } else {
                    state.copy(detailLoading = false, detail = data)
                }
            }
        }
    }

    fun dismissDetail() {
        _ui.update { it.copy(selectedRow = null, detail = null, detailError = null, detailLoading = false) }
    }

    // ==================== 登记表单 ====================

    fun loadForm() {
        val svc = service ?: return
        if (_ui.value.formLoading) return
        _ui.update { it.copy(formLoading = true, formError = null) }
        viewModelScope.launch {
            val res = svc.loadLostFoundNewForm()
            val session = res.data
            if (!res.success || session == null) {
                _ui.update { it.copy(formLoading = false, formError = res.error ?: "加载失物招领登记表单失败") }
                return@launch
            }
            _ui.update { state ->
                state.copy(
                    formLoading = false,
                    formError = null,
                    formSession = session,
                    item = state.item.ifBlank { session.initialItem },
                    place = state.place.ifBlank { session.initialPlace },
                    date = state.date.ifBlank { session.initialDate.ifBlank { todayText() } },
                )
            }
        }
    }

    fun setType(type: LostFoundType) {
        _ui.update { it.copy(type = type, formMessage = null) }
    }

    fun updateItem(value: String) {
        _ui.update { it.copy(item = value, formMessage = null) }
    }

    fun updatePlace(value: String) {
        _ui.update { it.copy(place = value, formMessage = null) }
    }

    fun updateDate(value: String) {
        _ui.update { it.copy(date = value, formMessage = null) }
    }

    fun uploadSelectedImages(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val session = _ui.value.formSession ?: return
        val svc = service ?: return
        val appContext = context.applicationContext
        viewModelScope.launch {
            for (uri in uris) {
                val prepared = withContext(Dispatchers.IO) { readValidatedImage(appContext, uri, session.maxUploadSizeMb) }
                if (prepared.error != null) {
                    _ui.update { it.copy(formMessage = prepared.error) }
                    continue
                }
                val itemId = UUID.randomUUID().toString()
                val isFirst = _ui.value.attachments.none { it.uploadedFileId != null }
                _ui.update {
                    it.copy(
                        attachments = it.attachments + LostFoundAttachmentItem(
                            localId = itemId,
                            fileName = prepared.fileName,
                            mimeType = prepared.mimeType,
                            localUri = uri,
                            status = LostFoundUploadStatus.Uploading,
                        ),
                        formMessage = null,
                    )
                }
                val res = svc.uploadLostFoundAttachment(
                    session = session,
                    fileName = prepared.fileName,
                    mimeType = prepared.mimeType,
                    fileBytes = prepared.bytes,
                    localUri = uri.toString(),
                    isFirstUpload = isFirst,
                )
                val uploaded = res.data
                _ui.update { state ->
                    state.copy(
                        attachments = state.attachments.map { item ->
                            if (item.localId != itemId) item
                            else if (res.success && uploaded != null) item.copy(status = LostFoundUploadStatus.Uploaded(uploaded))
                            else item.copy(status = LostFoundUploadStatus.Failed(res.error ?: "上传失败"))
                        },
                    )
                }
            }
        }
    }

    fun removeAttachment(localId: String) {
        _ui.update { state -> state.copy(attachments = state.attachments.filterNot { it.localId == localId }) }
    }

    fun submit() {
        val cur = _ui.value
        val session = cur.formSession ?: return
        val svc = service ?: return
        if (cur.submitting) return
        if (cur.item.isBlank()) {
            _ui.update { it.copy(formMessage = "请填写物品名称") }
            return
        }
        if (cur.date.isBlank()) {
            _ui.update { it.copy(formMessage = "请填写时间（如 2026-12-19）") }
            return
        }
        if (cur.uploadingAttachmentCount > 0) {
            _ui.update { it.copy(formMessage = "附件仍在上传，请稍候") }
            return
        }
        _ui.update { it.copy(submitting = true, formMessage = null) }
        viewModelScope.launch {
            val res = svc.submitLostFound(
                session = session,
                type = cur.type,
                item = cur.item,
                place = cur.place,
                date = cur.date,
                attachmentIds = cur.uploadedAttachmentIds,
            )
            if (!res.success) {
                _ui.update { it.copy(submitting = false, formMessage = res.error ?: "提交失物招领失败") }
                return@launch
            }
            when (val op = res.data ?: OneStopOperationResult.Unconfirmed) {
                is OneStopOperationResult.Success -> _ui.update {
                    it.copy(submitting = false, submittedRequestId = op.requestId, formMessage = null)
                }
                is OneStopOperationResult.Rejected -> _ui.update {
                    it.copy(submitting = false, formMessage = op.message)
                }
                OneStopOperationResult.Unconfirmed -> _ui.update {
                    it.copy(
                        submitting = false,
                        formMessage = "提交结果未确认：可能已进入学校流程，请到「失物招领查询」或学校门户核实后再决定是否重试",
                    )
                }
            }
        }
    }

    fun resetForm() {
        _ui.update {
            it.copy(
                submittedRequestId = null,
                formMessage = null,
                formError = null,
                formSession = null,
                type = LostFoundType.LOST,
                item = "",
                place = "",
                date = "",
                attachments = emptyList(),
            )
        }
        loadForm()
    }

    fun clearFormMessage() {
        _ui.update { it.copy(formMessage = null) }
    }

    private fun todayText(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
}
