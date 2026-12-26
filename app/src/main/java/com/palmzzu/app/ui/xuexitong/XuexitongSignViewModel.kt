package com.palmzzu.app.ui.xuexitong

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.data.prefs.XuexitongSignPlacePrefsStore
import com.palmzzu.app.data.repo.XuexitongSignRepository
import com.palmzzu.app.domain.NavPoint
import com.palmzzu.app.domain.xuexitong.DeviceLocationFix
import com.palmzzu.app.domain.xuexitong.LocationSignRequest
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignPlace
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignStopReason
import com.palmzzu.app.domain.xuexitong.SignVerdict
import com.palmzzu.app.domain.xuexitong.XuexitongCoordinates
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 学习通定位签到页的界面状态（仅内存；课程/活动不落盘，离开再进重新拉）。 */
data class XuexitongSignUiState(
    val sessionState: SignSessionState = SignSessionState.NOT_CONNECTED,
    val submitting: Boolean = false,
    // 「今日签到」发现区：课程 + 该课程的签到活动
    val courses: List<SignCourse> = emptyList(),
    val coursesLoading: Boolean = false,
    val coursesLoaded: Boolean = false,
    val coursesError: String? = null,
    val selectedCourse: SignCourse? = null,
    val activities: List<SignActivity> = emptyList(),
    val activitiesLoading: Boolean = false,
    val activitiesError: String? = null,
    // 签到表单（目标 + 类型 + 坐标/地址 + 抖动）
    val activeId: String = "",
    val courseId: String = "",
    val classId: String = "",
    val kind: SignKind = SignKind.LOCATION_SUBMIT,
    val latitude: String = "",
    val longitude: String = "",
    /** 本机地点备注（仅作标签/常用地点本地展示，绝不作为学习通 address 上传）。 */
    val address: String = "",
    val jitter: Boolean = true,
    /** 服务端签到要求推断出的类型（非定位类型会一直拦着，不给提交）。 */
    val inferredKind: SignKind? = null,
    /** 旧表单保留字段（仓库以签前 getAttendInfo 实测为准，页面不再预填活动列表的 status）。 */
    val statusBefore: String = "",
    // 签到要求
    val activeInfoLoading: Boolean = false,
    val activeInfoMessage: String? = null,
    val activeInfoError: Boolean = false,
    // 手动输入（折叠区）
    val showManual: Boolean = false,
    val inputError: String? = null,
    val showConfirm: Boolean = false,
    val result: SignFlowResult? = null,
    // 定位辅助：系统定位 / 粘贴高德 / 常用地点（只用于帮用户换算并填入坐标，提交仍走二次确认）
    val locating: Boolean = false,
    val locationNote: String? = null,
    val locationNoteError: Boolean = false,
    val locationPermissionDenied: Boolean = false,
    val savedPlaces: List<SignPlace> = emptyList(),
    val lastPlace: SignPlace? = null,
) {
    /** 当前活动 ID 是否已经填了（链接算已填，真正解析在纯规则里做）。 */
    val hasTarget: Boolean
        get() = XuexitongSignRules.parseManualInput(activeId).activeId.isNotEmpty()
}

/**
 * 学习通定位签到页 ViewModel。
 *
 * 默认参数直接接 `AppGraph.xuexitongSignRepository`（构造注入，单测可替换）。
 * 职责：发现区的拉课程/选课/拉活动/点活动自动填表并取签到要求；表单编辑与校验
 * （校验通过才弹二次确认，确认后才让仓库提交）；会话变化时清空本页输入/结果缓存。
 */
class XuexitongSignViewModel(
    private val repo: XuexitongSignRepository = AppGraph.xuexitongSignRepository,
    private val placeStore: XuexitongSignPlacePrefsStore = AppGraph.xuexitongSignPlacePrefsStore,
) : ViewModel() {

    private val _state = MutableStateFlow(XuexitongSignUiState())
    val state: StateFlow<XuexitongSignUiState> = _state.asStateFlow()

    private var lastSignature: String? = null
    private var coursesJob: Job? = null
    private var activitiesJob: Job? = null
    private var activeInfoJob: Job? = null

    init {
        lastSignature = repo.sessionSignature()
        viewModelScope.launch {
            repo.sessionState.collect { st -> _state.update { it.copy(sessionState = st) } }
        }
        viewModelScope.launch {
            repo.submitting.collect { busy -> _state.update { it.copy(submitting = busy) } }
        }
        viewModelScope.launch {
            placeStore.flow
                .catch { /* 本机存储读失败时退化为空列表，不影响签到 */ }
                .collect { snap ->
                    _state.update { it.copy(savedPlaces = snap.places, lastPlace = snap.lastSuccess) }
                }
        }
    }

    // ───────────────────────── 前台 / 会话 ─────────────────────────

    /**
     * 页面回到前台：重读会话；换了账号/刚重登（签名变了）清空本页输入与结果缓存；
     * 会话可签到且还没拉过课程时自动拉一次课程（只读、仅内存缓存）。
     */
    fun onForeground() {
        repo.reload()
        val signature = repo.sessionSignature()
        if (signature != lastSignature) {
            lastSignature = signature
            resetForAccountChange()
        }
        val sessionState = repo.sessionState.value
        _state.update { it.copy(sessionState = sessionState) }
        if (sessionState == SignSessionState.READY && !_state.value.coursesLoaded && !_state.value.coursesLoading) {
            loadCourses()
        }
    }

    private fun resetForAccountChange() {
        coursesJob?.cancel()
        activitiesJob?.cancel()
        activeInfoJob?.cancel()
        val keepPlaces = _state.value.savedPlaces
        val keepLast = _state.value.lastPlace
        _state.value = XuexitongSignUiState(
            sessionState = repo.sessionState.value,
            submitting = repo.submitting.value,
            savedPlaces = keepPlaces,
            lastPlace = keepLast,
        )
    }

    private fun syncSession() {
        repo.reload()
        _state.update { it.copy(sessionState = repo.sessionState.value) }
    }

    /** 右上角刷新：重读会话并重拉课程；已选课程的话顺带重拉活动。 */
    fun refreshAll() {
        repo.reload()
        val sessionState = repo.sessionState.value
        _state.update { it.copy(sessionState = sessionState) }
        if (sessionState != SignSessionState.READY) return
        loadCourses()
        _state.value.selectedCourse?.let { loadActivities(it) }
    }

    // ───────────────────────── 发现区：课程 / 活动 ─────────────────────────

    fun loadCourses() {
        if (_state.value.coursesLoading) return
        if (_state.value.sessionState != SignSessionState.READY) return
        coursesJob?.cancel()
        coursesJob = viewModelScope.launch {
            _state.update { it.copy(coursesLoading = true, coursesError = null) }
            when (val res = repo.fetchCourses()) {
                is SignFetchResult.Ok -> _state.update {
                    it.copy(
                        coursesLoading = false,
                        coursesLoaded = true,
                        courses = res.data,
                        coursesError = null,
                    )
                }
                is SignFetchResult.NeedLogin -> {
                    _state.update { it.copy(coursesLoading = false, coursesError = res.message) }
                    syncSession()
                }
                else -> _state.update { it.copy(coursesLoading = false, coursesError = fetchErrorText(res)) }
            }
        }
    }

    fun selectCourse(course: SignCourse) {
        _state.update {
            it.copy(
                selectedCourse = course,
                activities = emptyList(),
                activitiesError = null,
                // 换课程时清空旧目标（避免拿 A 课的活动配 B 课的班级 id）
                activeId = "",
                courseId = course.courseId,
                classId = course.classId,
                statusBefore = "",
                inferredKind = null,
                activeInfoMessage = null,
                activeInfoError = false,
                latitude = "",
                longitude = "",
                address = "",
                locating = false,
                locationNote = null,
                locationNoteError = false,
                locationPermissionDenied = false,
                inputError = null,
                result = null,
                showConfirm = false,
            )
        }
        loadActivities(course)
    }

    private fun loadActivities(course: SignCourse) {
        activitiesJob?.cancel()
        activitiesJob = viewModelScope.launch {
            _state.update { it.copy(activitiesLoading = true, activitiesError = null, activities = emptyList()) }
            when (val res = repo.fetchActiveList(course.courseId, course.classId)) {
                is SignFetchResult.Ok -> {
                    if (isCurrentCourse(course)) {
                        _state.update { it.copy(activitiesLoading = false, activities = res.data, activitiesError = null) }
                    }
                }
                is SignFetchResult.NeedLogin -> {
                    _state.update { it.copy(activitiesLoading = false, activitiesError = res.message) }
                    syncSession()
                }
                else -> {
                    if (isCurrentCourse(course)) {
                        _state.update { it.copy(activitiesLoading = false, activitiesError = fetchErrorText(res)) }
                    }
                }
            }
        }
    }

    /** 重拉已选课程的签到活动（不动表单）。 */
    fun reloadActivities() {
        _state.value.selectedCourse?.let { loadActivities(it) }
    }

    private fun isCurrentCourse(course: SignCourse): Boolean =
        _state.value.selectedCourse?.let { it.courseId == course.courseId && it.classId == course.classId } == true

    /** 点活动：自动填 activeId/courseId/classId，并立即取签到要求带出坐标/地址/类型。 */
    fun pickActivity(activity: SignActivity) {
        val course = _state.value.selectedCourse
        _state.update {
            it.copy(
                activeId = activity.id,
                courseId = activity.courseId.ifBlank { course?.courseId.orEmpty() },
                classId = activity.classId.ifBlank { course?.classId.orEmpty() },
                statusBefore = "",
                kind = SignKind.LOCATION_SUBMIT,
                latitude = "",
                longitude = "",
                address = "",
                locating = false,
                locationNote = null,
                locationNoteError = false,
                locationPermissionDenied = false,
                inferredKind = null,
                activeInfoMessage = null,
                activeInfoError = false,
                inputError = null,
                result = null,
                showManual = false,
                showConfirm = false,
            )
        }
        fetchRequirement()
    }

    // ───────────────────────── 签到要求 ─────────────────────────

    fun fetchRequirement() {
        val current = _state.value
        val activeId = XuexitongSignRules.parseManualInput(current.activeId).activeId
        if (activeId.isEmpty()) {
            _state.update { it.copy(inputError = "活动 ID 需要是数字，或含 activeId= 的分享链接") }
            return
        }
        activeInfoJob?.cancel()
        activeInfoJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    activeInfoLoading = true,
                    activeInfoMessage = null,
                    activeInfoError = false,
                    inputError = null,
                )
            }
            when (val res = repo.fetchActiveInfo(current.activeId)) {
                is SignFetchResult.Ok -> applyActiveInfo(res.data)
                is SignFetchResult.NeedLogin -> {
                    _state.update {
                        it.copy(activeInfoLoading = false, activeInfoMessage = res.message, activeInfoError = true)
                    }
                    syncSession()
                }
                else -> _state.update {
                    it.copy(
                        activeInfoLoading = false,
                        activeInfoMessage = fetchErrorText(res),
                        activeInfoError = true,
                    )
                }
            }
        }
    }

    private fun applyActiveInfo(info: SignActiveInfo) {
        val lat = XuexitongSignRules.normalizeFieldValue(info.latitude)
        val lon = XuexitongSignRules.normalizeFieldValue(info.longitude)
        val addr = XuexitongSignRules.normalizeAddress(info.locationText)
        val inferred = XuexitongSignRules.inferKind(info)
        _state.update { s ->
            val nextKind: SignKind
            val unsupported: Boolean
            val note: String?
            when {
                inferred == null -> {
                    nextKind = s.kind
                    unsupported = false
                    note = "没认出这条的签到类型；若是位置签到，请手动选对方式并核对坐标。"
                }
                inferred.isLocation -> {
                    nextKind = inferred
                    unsupported = false
                    var msg = "已读取签到要求：${inferred.label}"
                    if (lat.isBlank() || lon.isBlank()) msg += "（服务器没给全坐标，请手填纬度/经度）"
                    note = msg
                }
                else -> {
                    nextKind = s.kind
                    unsupported = true
                    note = XuexitongSignRules.unsupportedReason(inferred)
                }
            }
            s.copy(
                activeInfoLoading = false,
                latitude = lat.ifBlank { s.latitude },
                longitude = lon.ifBlank { s.longitude },
                address = addr.ifBlank { s.address },
                kind = nextKind,
                inferredKind = inferred,
                activeInfoMessage = note,
                activeInfoError = unsupported,
                locationNote = if (lat.isNotBlank() && lon.isNotBlank()) null else s.locationNote,
                locationNoteError = if (lat.isNotBlank() && lon.isNotBlank()) false else s.locationNoteError,
            )
        }
    }

    // ───────────────────────── 表单编辑 ─────────────────────────

    fun setActiveId(value: String) = editTarget { it.copy(activeId = value) }
    fun setCourseId(value: String) = editTarget { it.copy(courseId = value) }
    fun setClassId(value: String) = editTarget { it.copy(classId = value) }
    fun setLatitude(value: String) = editTarget {
        it.copy(
            latitude = value,
            locationNote = null,
            locationNoteError = false,
            locationPermissionDenied = false,
        )
    }
    fun setLongitude(value: String) = editTarget {
        it.copy(
            longitude = value,
            locationNote = null,
            locationNoteError = false,
            locationPermissionDenied = false,
        )
    }
    fun setAddress(value: String) = editTarget { it.copy(address = value) }
    fun setJitter(enabled: Boolean) = editTarget { it.copy(jitter = enabled) }

    /** 手动切换签到方式：只接受两种定位类型（非定位类型由签到要求拦截，不给选）。 */
    fun setKind(kind: SignKind) {
        if (!kind.isLocation) return
        editTarget { it.copy(kind = kind) }
    }

    fun toggleManual() {
        _state.update { it.copy(showManual = !it.showManual, inputError = null) }
    }

    private fun editTarget(transform: (XuexitongSignUiState) -> XuexitongSignUiState) {
        _state.update { s ->
            transform(s).copy(inputError = null, result = null, showConfirm = false)
        }
    }

    // ───────────────────────── 定位辅助：系统定位 / 高德粘贴 / 常用地点 ─────────────────────────

    fun beginLocating() {
        editTarget {
            it.copy(
                locating = true,
                locationNote = "正在获取当前位置…",
                locationNoteError = false,
                locationPermissionDenied = false,
            )
        }
    }

    /** 定位协程结束（成功 / 失败 / 取消都由页面 finally 调用），确保按钮不卡在「定位中」。 */
    fun finishLocating() {
        _state.update { if (it.locating) it.copy(locating = false) else it }
    }

    /** 系统定位原始坐标是 WGS-84，填入前换算成学习通要的 BD-09。 */
    fun applyDeviceFix(fix: DeviceLocationFix) {
        val (lat, lon) = XuexitongCoordinates.wgs84ToBd09(fix.latitude, fix.longitude)
        val (latText, lonText) = XuexitongCoordinates.format(lat, lon)
        if (!XuexitongSignRules.isValidCoordinate(latText, lonText)) {
            setLocationError("定位结果异常，请重试或改用「粘贴高德位置」")
            return
        }
        val accuracy = fix.accuracyMeters
        val poorAccuracy = accuracy != null && accuracy > ACCURACY_WARN_M
        val note = buildString {
            append("已获取当前位置并换算为学习通使用的百度坐标（BD-09）")
            if (accuracy != null) append(" · 精度约 ±${accuracy.roundToInt()} 米")
            append(if (fix.fromLastKnown) " · 最近一次定位，不是刚刷新" else " · 刚刚获取")
            if (poorAccuracy) append("；精度较差，可重试或粘贴高德位置")
        }
        editTarget {
            it.copy(
                latitude = latText,
                longitude = lonText,
                locating = false,
                locationNote = note,
                locationNoteError = poorAccuracy,
                locationPermissionDenied = false,
            )
        }
    }

    fun setLocationError(message: String) {
        _state.update {
            it.copy(
                locating = false,
                locationNote = message,
                locationNoteError = true,
                locationPermissionDenied = false,
            )
        }
    }

    fun setLocationPermissionDenied() {
        _state.update {
            it.copy(
                locating = false,
                locationNote = "没有定位权限：可到系统设置开启，或用「粘贴高德位置」。",
                locationNoteError = true,
                locationPermissionDenied = true,
            )
        }
    }

    /** 高德分享坐标是 GCJ-02，填入前换算成学习通要的 BD-09。 */
    fun applyPastedPoint(point: NavPoint) {
        val (lat, lon) = XuexitongCoordinates.gcj02ToBd09(point.lat, point.lng)
        val (latText, lonText) = XuexitongCoordinates.format(lat, lon)
        editTarget {
            it.copy(
                latitude = latText,
                longitude = lonText,
                locating = false,
                locationNote = "已填入高德位置并换算为学习通使用的百度坐标（BD-09），请核对。",
                locationNoteError = false,
                locationPermissionDenied = false,
            )
        }
    }

    /** 一键填入本机保存的地点 / 上次成功坐标（已是 BD-09，不再换算）。 */
    fun applySavedPlace(place: SignPlace) {
        editTarget {
            it.copy(
                latitude = place.latitude,
                longitude = place.longitude,
                address = place.address,
                locating = false,
                locationNote = "已填入「${place.label}」",
                locationNoteError = false,
                locationPermissionDenied = false,
            )
        }
    }

    /** 把当前填的坐标保存为常用地点；标签留空时用地址或「常用地点」。 */
    fun saveCurrentPlace(label: String) {
        val s = _state.value
        if (s.kind != SignKind.LOCATION_SUBMIT) return
        if (!XuexitongSignRules.isValidCoordinate(s.latitude, s.longitude)) return
        val now = System.currentTimeMillis()
        val trimmed = label.trim().take(MAX_PLACE_LABEL)
        val place = SignPlace(
            id = now.toString(),
            label = trimmed.ifBlank { s.address.trim().take(MAX_PLACE_LABEL).ifBlank { "常用地点" } },
            latitude = s.latitude.trim(),
            longitude = s.longitude.trim(),
            address = s.address.trim(),
            savedAt = now,
        )
        viewModelScope.launch { placeStore.addPlace(place) }
    }

    fun deleteSavedPlace(id: String) {
        viewModelScope.launch { placeStore.removePlace(id) }
    }

    fun clearLastPlace() {
        viewModelScope.launch { placeStore.clearLastSuccess() }
    }

    // ───────────────────────── 二次确认与提交 ─────────────────────────

    /** 点「签到」：纯校验通过才弹二次确认；失败把原因写进 inputError，不弹窗不发请求。 */
    fun requestConfirm() {
        val error = validationMessage(_state.value)
        if (error != null) {
            _state.update { it.copy(inputError = error, showConfirm = false) }
            return
        }
        _state.update { it.copy(inputError = null, showConfirm = true) }
    }

    fun dismissConfirm() {
        _state.update { it.copy(showConfirm = false) }
    }

    private fun validationMessage(s: XuexitongSignUiState): String? {
        val invalid = XuexitongSignRules.validateSignInput(
            activeIdInput = s.activeId,
            courseIdInput = s.courseId,
            classIdInput = s.classId,
            kind = s.kind,
            latitudeInput = s.latitude,
            longitudeInput = s.longitude,
        )
        if (invalid != null) return invalid
        val inferred = s.inferredKind
        if (inferred != null && !inferred.isLocation) return XuexitongSignRules.unsupportedReason(inferred)
        return null
    }

    /** 确认框里点「确认签到」：关弹窗 → 交给仓库（防重、抖动、地址反解析、预签到、上报链、签到、考勤核验）。 */
    fun confirmSubmit() {
        val current = _state.value
        if (current.submitting) return
        _state.update { it.copy(showConfirm = false, inputError = null) }
        val request = LocationSignRequest(
            activeId = XuexitongSignRules.parseManualInput(current.activeId).activeId,
            courseId = current.courseId.trim(),
            classId = current.classId.trim(),
            kind = current.kind,
            address = current.address,
            latitude = current.latitude,
            longitude = current.longitude,
            jitter = current.jitter,
            statusBefore = current.statusBefore,
        )
        viewModelScope.launch {
            val result = repo.submitLocationSign(request)
            _state.update { it.copy(result = result) }
            syncSession()
            if (result is SignFlowResult.Finished) {
                if (result.verdict == SignVerdict.CONFIRMED && request.kind == SignKind.LOCATION_SUBMIT) {
                    rememberLastSuccess(request, current)
                }
                val course = _state.value.selectedCourse
                if (course != null && course.courseId == request.courseId && course.classId == request.classId) {
                    refreshActivitiesSilently(course)
                }
            }
            if (result is SignFlowResult.Stopped &&
                (result.reason == SignStopReason.NEED_LOGIN || result.reason == SignStopReason.NOT_READY)
            ) {
                syncSession()
            }
        }
    }

    /** 只有确认签上（CONFIRMED）才记住这次提交的坐标，供下次一键填入。 */
    private fun rememberLastSuccess(request: LocationSignRequest, snapshot: XuexitongSignUiState) {
        if (!XuexitongSignRules.isValidCoordinate(request.latitude, request.longitude)) return
        val label = snapshot.address.trim().take(MAX_PLACE_LABEL).ifBlank {
            snapshot.selectedCourse?.name?.trim()?.take(MAX_PLACE_LABEL)?.ifBlank { null } ?: "上次签到位置"
        }
        val place = SignPlace(
            id = "last_success",
            label = label,
            latitude = request.latitude.trim(),
            longitude = request.longitude.trim(),
            address = snapshot.address.trim(),
            savedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch { placeStore.saveLastSuccess(place) }
    }

    private fun refreshActivitiesSilently(course: SignCourse) {
        activitiesJob?.cancel()
        activitiesJob = viewModelScope.launch {
            val res = repo.fetchActiveList(course.courseId, course.classId)
            if (res is SignFetchResult.Ok && isCurrentCourse(course)) {
                _state.update { it.copy(activities = res.data, activitiesError = null) }
            }
        }
    }

    private fun fetchErrorText(res: SignFetchResult<*>): String = when (res) {
        is SignFetchResult.NeedLogin -> res.message
        is SignFetchResult.Ended -> res.message
        is SignFetchResult.NetworkError -> res.message
        is SignFetchResult.ParseFailed -> res.message
        is SignFetchResult.Rejected -> res.message
        is SignFetchResult.RateLimited -> res.message
        is SignFetchResult.Ok -> ""
    }

    companion object {
        private const val ACCURACY_WARN_M = 200f
        private const val MAX_PLACE_LABEL = 20
    }
}