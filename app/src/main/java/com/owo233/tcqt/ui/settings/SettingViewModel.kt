package com.owo233.tcqt.ui.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.owo233.tcqt.core.action.ActionUiType
import com.owo233.tcqt.core.config.ConfigBackupManager
import com.owo233.tcqt.core.config.PngIconCodec
import com.owo233.tcqt.core.config.TCQTSetting
import com.owo233.tcqt.core.dexkit.DexKitCache
import com.owo233.tcqt.core.env.Toasts
import com.owo233.tcqt.core.log.ActionErrorStore
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.host.service.AntiRecallConfig
import com.owo233.tcqt.ui.settings.model.CategoryDirectory
import com.owo233.tcqt.ui.settings.model.FeatureErrorUiState
import com.owo233.tcqt.ui.settings.model.FeatureItemUiState
import com.owo233.tcqt.ui.settings.model.FeatureOptionGroup
import com.owo233.tcqt.ui.settings.model.FeatureSliderField
import com.owo233.tcqt.ui.settings.model.SettingFeature
import com.owo233.tcqt.ui.settings.model.TextAreaField
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import com.owo233.tcqt.ui.settings.model.normalizeSliderValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.TopAppBarState
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

class SettingViewModel : ViewModel() {

    private val topBarStates = mutableMapOf<String, TopAppBarState>()

    fun getTopBarState(path: String) = topBarStates.getOrPut(path) {
        TopAppBarState(-Float.MAX_VALUE, 0f, 0f)
    }

    private val scrollStates = mutableMapOf<String, LazyListState>()

    fun getScrollState(path: String): LazyListState {
        return scrollStates.getOrPut(path) { LazyListState() }
    }

    private val definitions = TCQTSetting.settingMap

    private val editSession = SettingsEditSession(mutableStateMapOf(), mutableStateMapOf())

    var isImportingPngIcon by mutableStateOf(false)
        private set

    internal val navigationStack = navBackStackOf(SettingsRoute())
    internal val tabPager = PagerState { SettingsTab.entries.size }
    private val currentRoute get() = navigationStack.last() as SettingsRoute

    val detailFeatureKey: String?
        get() = currentRoute.takeIf { it.page == SettingsPage.Feature }?.key
    val isErrorOverviewActive get() = currentRoute.page == SettingsPage.Errors

    fun openAppearance() {
        if (navigationStack.showsSettingsTabs && !isSearchActive) tabPager.requestScrollToPage(SettingsTab.General.ordinal)
    }

    internal fun feature(key: String): FeatureItemUiState? =
        featureByKey[key]?.let(::toFeatureItemUiState)

    private val actionErrors = mutableStateMapOf<String, FeatureErrorUiState>()
    private var errorReloadJob: Job? = null

    // ───── All features (flat) ─────

    private val allFeatures: List<SettingFeature> =
        FeatureCatalog.getAllFeatures()

    private val featureByKey: Map<String, SettingFeature> = allFeatures.associateBy { it.key }

    private val optionGroupByKey: Map<String, FeatureOptionGroup> =
        allFeatures.flatMap { it.optionGroups }.associateBy { it.key }

    private val sliderByKey: Map<String, FeatureSliderField> =
        allFeatures.flatMap { it.sliders }.associateBy { it.key }

    private val textAreaByKey: Map<String, TextAreaField> =
        allFeatures.flatMap { it.textAreas }.associateBy { it.key }

    // ───── Category tree ─────

    private val directory = CategoryDirectory(allFeatures)

    // ───── Navigation ─────

    val currentPath: String
        get() = navigationStack.filterIsInstance<SettingsRoute>()
            .last { it.page == SettingsPage.Directory }.key

    // ───── Search ─────

    internal val search = SettingsSearchState(
        readHistory = { TCQTSetting.getRawString("search_history") },
        writeHistory = { TCQTSetting.putRawString("search_history", it) },
        failure = { Log.e("Failed to persist search history", it) },
    )
    val searchQuery: String get() = search.query
    val isSearchActive: Boolean get() = search.active
    val searchHistory get() = search.history

    private val pngImport = PngImportCoordinator<Pair<ContentResolver, Uri>>(
        scope = viewModelScope,
        validKey = { key -> allFeatures.any { feature -> feature.textAreas.any { it.key == key && it.isPngIcon } } },
        read = { [resolver, uri] ->
            withContext(Dispatchers.IO) {
                requireNotNull(resolver.openInputStream(uri)) { "无法打开 PNG 图片" }.use(PngIconCodec::importPng)
            }
        },
        apply = ::setTextValue,
        busy = { isImportingPngIcon = it },
        failure = { Log.w("Failed to import custom PNG icon", it); Toasts.error(it.message ?: "PNG 图片读取失败") },
    )

    internal val transfer = SettingsTransfer(viewModelScope) { settings ->
        pngImport.cancel()
        editSession.reload(settings)
    }

    // ───── Stats (computed dynamically using derivedStateOf) ─────

    val enabledCount: Int by derivedStateOf {
        allFeatures.count { it.uiType == ActionUiType.SWITCH && isFeatureUiEnabled(it.key) }
    }

    val disabledCount: Int by derivedStateOf {
        allFeatures.count { it.uiType == ActionUiType.SWITCH && !isFeatureUiEnabled(it.key) }
    }

    val errorCount: Int by derivedStateOf {
        allFeatures.count { actionErrors.containsKey(it.key) }
    }

    // ───── Pending ─────

    val hasPendingChanges: Boolean get() = editSession.changeCount > 0
    val pendingChangeCount: Int get() = editSession.changeCount

    // ───── Derived state ─────

    val errorFeatures: State<List<SettingFeature>> = derivedStateOf {
        allFeatures
            .filter { actionErrors.containsKey(it.key) }
            .sortedByDescending { actionErrors[it.key]?.occurredAt ?: 0L }
    }

    internal fun categoryTitle(path: String): String =
        if (path.isEmpty()) "设置" else path.substringAfterLast('/')

    init {
        AntiRecallConfig.migrateLegacyOptions()
        reloadPersistedSettings()
        reloadActionErrors()
        search.load()
    }

    // ───── Navigation ─────

    fun navigateTo(fullPath: String) {
        navigationStack.add(SettingsRoute(key = fullPath))
    }

    fun navigateUp(): Boolean {
        if (currentRoute == search.session?.owner) {
            exitSearch()
            return true
        }
        if (navigationStack.size == 1) return false
        navigationStack.removeAt(navigationStack.lastIndex)
        return true
    }

    fun navigateToRoot() {
        search.exit()
        navigationStack.removeRange(1, navigationStack.size)
        tabPager.requestScrollToPage(SettingsTab.Features.ordinal)
    }

    fun openErrorOverview() {
        if (errorCount == 0) return
        navigationStack.add(SettingsRoute(SettingsPage.Errors))
    }

    // ───── Search ─────

    fun enterSearch() {
        getScrollState("search").requestScrollToItem(0)
        search.enter(currentRoute)
    }
    fun exitSearch() = search.exit()
    fun updateSearchQuery(value: String) = search.update(value)
    fun clearSearchQuery() = updateSearchQuery("")
    fun addSearchHistory(query: String) = search.add(query)
    fun clearSearchHistory() = search.clear()

    // ───── Feature interaction ─────

    fun openFeatureDetails(key: String) {
        if (featureByKey.containsKey(key)) navigationStack.add(SettingsRoute(SettingsPage.Feature, key))
    }

    fun openContactPicker(settingKey: String) {
        if (textAreaByKey[settingKey]?.isContactPicker == true) {
            navigationStack.add(SettingsRoute(SettingsPage.ContactPicker, settingKey))
        }
    }

    internal fun contactPickerField(settingKey: String): TextAreaUiState? =
        textAreaByKey[settingKey]?.takeIf { it.isContactPicker }?.let(::textAreaState)

    fun reloadActionErrors() {
        errorReloadJob?.cancel()
        errorReloadJob = viewModelScope.launch {
            // 文件枚举、跨进程文件锁和 JSON 解码不应阻塞设置页首帧。
            val errors = withContext(Dispatchers.IO) {
                ActionErrorStore.readAll().mapValues { (_, record) ->
                    FeatureErrorUiState(
                        occurredAt = record.occurredAt,
                        processName = record.processName,
                        stage = record.stage,
                        summary = record.summary,
                        details = record.details,
                    )
                }
            }
            actionErrors.clear()
            actionErrors.putAll(errors)
            if (actionErrors.keys.none(featureByKey::containsKey)) {
                navigationStack.removeAll { (it as SettingsRoute).page == SettingsPage.Errors }
            }
        }
    }

    fun clearActionError(key: String) {
        errorReloadJob?.cancel()
        ActionErrorStore.clear(key)
        actionErrors.remove(key)
        reloadActionErrors()
        if (actionErrors.keys.none(featureByKey::containsKey)) {
            navigationStack.removeAll { (it as SettingsRoute).page == SettingsPage.Errors }
        }
    }

    fun setFeatureEnabled(key: String, value: Boolean) {
        val feature = featureByKey[key]
        if (feature?.uiType == ActionUiType.ENTRY) return
        if (!FeatureCatalog.isInitReady(key)) return

        editSession.update(key, value)
        search.rememberEdit()
    }

    fun setOptionValue(key: String, value: Int) {
        editSession.update(key, optionGroupByKey[key]?.normalizeValue(value) ?: value)
        search.rememberEdit()
    }

    /** Slider 值按自身 min/max 收敛后进入待保存状态。 */
    fun setSliderValue(key: String, value: Int) {
        val slider = sliderByKey[key]
        val clamped = slider?.let { normalizeSliderValue(value, it.min, it.max, it.step) } ?: value
        editSession.update(key, clamped)
        search.rememberEdit()
    }

    fun setTextValue(key: String, value: String) {
        editSession.update(key, value)
        search.rememberEdit()
    }

    fun beginPngIconSelection(key: String): Boolean = pngImport.select(key)

    fun importPngIcon(resolver: ContentResolver, uri: Uri?) = pngImport.receive(uri?.let { resolver to it })

    fun saveChanges(): Boolean = runCatching {
        editSession.save(TCQTSetting::applyEdits)
        search.commitQueries()
        true
    }.getOrElse {
        Log.e("Failed to save settings", it)
        Toasts.error("配置保存失败，请重试")
        false
    }

    override fun onCleared() {
        pngImport.cancel()
    }

    fun clearAllSettings() {
        TCQTSetting.clearAll()
        AntiRecallConfig.migrateLegacyOptions()
        DexKitCache.clearCache()

        topBarStates.clear()
        scrollStates.clear()
        search.reset()

        reloadPersistedSettings()
    }

    fun reloadPersistedSettings() {
        pngImport.cancel()
        editSession.reload(TCQTSetting.snapshot(definitions))
    }

    fun backup(context: Context, directory: Uri? = null, flags: Int = 0) {
        val app = context.applicationContext
        transfer.start { ConfigBackupManager.backup(app, directory, flags) }
    }

    fun restore(context: Context, uri: Uri) {
        val app = context.applicationContext
        transfer.start { ConfigBackupManager.restoreConfig(app, uri) }
    }

    internal fun categoriesAt(path: String) = directory.categoriesAt(path, ::isFeatureUiEnabled)

    internal fun featuresAt(path: String, query: String? = null): List<SettingFeature> {
        if (query == null) return directory.featuresAt(path)
        if (query.isBlank()) return emptyList()
        val ranked = FeatureSearch.rank(allFeatures.map {
            FeatureSearch.Entry(it.key, it.label, it.desc, it.order)
        }, query)
        return ranked.mapNotNull(featureByKey::get)
    }

    internal fun toFeatureItemUiState(feature: SettingFeature): FeatureItemUiState {
        val initReady = FeatureCatalog.isInitReady(feature.key)
        return FeatureItemUiState(
            feature = feature,
            enabled = initReady && effectiveBoolean(feature.key),
            hasPending = hasPendingFor(feature),
            error = actionErrors[feature.key],
            initReady = initReady,
        )
    }

    // ───── Internal: value helpers ─────

    private fun hasPendingFor(feature: SettingFeature): Boolean =
        editSession.hasChange(feature.key) ||
            feature.optionGroups.any { editSession.hasChange(it.key) } ||
            feature.sliders.any { editSession.hasChange(it.key) } ||
            feature.textAreas.any { editSession.hasChange(it.key) }

    private fun isFeatureUiEnabled(key: String): Boolean {
        return FeatureCatalog.isInitReady(key) && effectiveBoolean(key)
    }

    private fun effectiveBoolean(key: String): Boolean {
        return featureByKey[key]?.uiType != ActionUiType.ENTRY && editSession.boolean(key)
    }

    internal fun textAreaState(field: TextAreaField) = TextAreaUiState(
        key = field.key,
        label = field.label,
        placeholder = field.placeholder,
        value = editSession.string(field.key),
        isPngIcon = field.isPngIcon,
        isColor = field.isColor,
        isContactPicker = field.isContactPicker,
        contactType = field.contactType,
    )

    internal fun currentSliderValue(field: FeatureSliderField) =
        editSession.int(field.key, field.defaultValue).coerceIn(field.min, field.max)

    internal fun currentOptionValue(group: FeatureOptionGroup): Int {
        val baseValue = group.normalizeValue(editSession.int(group.key, group.fallbackValue))
        return if (group.isMulti) {
            baseValue
        } else {
            group.options.firstOrNull { it.value == baseValue }?.value ?: group.fallbackValue
        }
    }
}
