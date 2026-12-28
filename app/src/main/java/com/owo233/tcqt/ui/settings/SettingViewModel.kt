package com.owo233.tcqt.ui.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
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
import com.owo233.tcqt.core.config.StreakPlan
import com.owo233.tcqt.core.config.TCQTSetting
import com.owo233.tcqt.core.dexkit.DexKitCache
import com.owo233.tcqt.core.env.Toasts
import com.owo233.tcqt.core.log.ActionErrorStore
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.host.service.AntiRecallConfig
import com.owo233.tcqt.host.service.StreakJournal
import com.owo233.tcqt.host.service.StreakSender
import com.owo233.tcqt.ui.settings.model.CategoryNode
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import com.owo233.tcqt.ui.settings.model.FeatureErrorUiState
import com.owo233.tcqt.ui.settings.model.FeatureItemUiState
import com.owo233.tcqt.ui.settings.model.FeatureOptionGroup
import com.owo233.tcqt.ui.settings.model.FeatureSliderField
import com.owo233.tcqt.ui.settings.model.FeatureSliderUiState
import com.owo233.tcqt.ui.settings.model.SettingFeature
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
    private val currentRoute get() = navigationStack.last() as SettingsRoute

    val detailFeatureKey: String?
        get() = currentRoute.takeIf { it.page == SettingsPage.Feature }?.key
    val isAppearanceActive get() = currentRoute.page == SettingsPage.Appearance
    val isAboutActive get() = currentRoute.page == SettingsPage.About
    val isErrorOverviewActive get() = currentRoute.page == SettingsPage.Errors

    fun openAppearance() { navigationStack.add(SettingsRoute(SettingsPage.Appearance)) }
    fun openAbout() { navigationStack.add(SettingsRoute(SettingsPage.About)) }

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

    private val textAreaByKey: Map<String, com.owo233.tcqt.ui.settings.model.TextAreaField> =
        allFeatures.flatMap { it.textAreas }.associateBy { it.key }

    // ───── Category tree ─────

    private val rootNodes: List<CategoryNode> = CategoryTreeBuilder.buildCategoryTree(allFeatures)

    // ───── Navigation ─────

    val currentPath: String
        get() = navigationStack.filterIsInstance<SettingsRoute>()
            .last { it.page == SettingsPage.Directory }.key

    val isAtRoot: Boolean get() = navigationStack.size == 1

    // ───── Search ─────

    private val search = SettingsSearchState(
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

    val errorFeatures: State<List<FeatureItemUiState>> = derivedStateOf {
        allFeatures
            .filter { actionErrors.containsKey(it.key) }
            .sortedByDescending { actionErrors[it.key]?.occurredAt ?: 0L }
            .map(::toFeatureItemUiState)
    }

    internal fun categoryTitle(path: String): String =
        if (path.isEmpty()) "设置"
        else resolveNode(path)?.let { it.label.ifBlank { it.name } } ?: path.substringAfterLast('/')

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
        if (navigationStack.size == 1) return false
        if (currentRoute.page == SettingsPage.Search) search.exit()
        navigationStack.removeAt(navigationStack.lastIndex)
        return true
    }

    fun navigateToRoot() {
        search.exit()
        navigationStack.removeRange(1, navigationStack.size)
    }

    fun openErrorOverview() {
        if (errorCount == 0) return
        navigationStack.add(SettingsRoute(SettingsPage.Errors))
    }

    // ───── Search ─────

    fun enterSearch() {
        search.enter()
        navigationStack.add(SettingsRoute(SettingsPage.Search))
    }
    fun exitSearch() {
        search.exit()
        navigationStack.removeAll { (it as SettingsRoute).page == SettingsPage.Search }
    }
    fun updateSearchQuery(value: String) = search.update(value)
    fun clearSearchQuery() = search.update("")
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

    internal fun contactPickerField(settingKey: String): TextAreaUiState? {
        val field = textAreaByKey[settingKey]?.takeIf { it.isContactPicker } ?: return null
        return TextAreaUiState(
            key = field.key,
            label = field.label,
            placeholder = field.placeholder,
            value = effectiveString(field.key),
            isContactPicker = true,
        )
    }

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

    internal val streakOwner get() = editSession.string(StreakPlan.OWNER)

    internal var testingStreak by mutableStateOf(false)
        private set
    internal var streakTestResult by mutableStateOf("")
        private set

    internal fun testStreak(plan: StreakPlan, token: String, owner: String) {
        if (testingStreak) return
        testingStreak = true
        streakTestResult = ""
        viewModelScope.launch {
            try {
                streakTestResult = withContext(Dispatchers.IO) {
                    plan.testOnce(owner, token, StreakJournal::account, StreakSender::prepare)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: NoSuchMethodException) {
                streakTestResult = "未找到 QQ 文本接口，请重新扫描 DexKit"
            } catch (error: Throwable) {
                streakTestResult = "发送异常（${error.javaClass.simpleName}），请核对会话"
            } finally {
                testingStreak = false
            }
        }
    }

    fun saveChanges(): Boolean = runCatching {
        if (editSession.boolean(StreakPlan.KEY) && listOf(
                StreakPlan.KEY, StreakPlan.TARGETS, StreakPlan.MESSAGE, StreakPlan.TIME
            ).any(editSession::hasChange)) {
            val account = StreakJournal.account()
            if (account == null) {
                Toasts.error("请先登录需要续火的 QQ 账号")
                return false
            }
            if (streakOwner.isNotBlank() && streakOwner != account && !editSession.hasChange(StreakPlan.TARGETS)) {
                Toasts.error("续火已绑定其他账号，请为当前账号重新选择对象")
                return false
            }
            try {
                StreakPlan.parse(effectiveString(StreakPlan.TARGETS), effectiveString(StreakPlan.MESSAGE),
                    effectiveString(StreakPlan.TIME))
            } catch (error: IllegalArgumentException) {
                Toasts.error(error.message.orEmpty())
                return false
            }
            editSession.update(StreakPlan.OWNER, account)
        }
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

    // ───── Internal: category building ─────

    internal fun categoriesAt(path: String): List<CategoryUiState> {
        val nodes =
            if (path.isEmpty()) {
                rootNodes
            } else {
                val node = resolveNode(path) ?: return emptyList()
                node.children
            }

        return nodes
            .filter { it.featureKeys.isNotEmpty() || it.children.isNotEmpty() }
            .filterNot { isCollapsibleNode(it) }
            .sortedWith(categoryNodeComparator)
            .map { node -> toCategoryUiState(node) }
    }

    /**
     * A leaf node with exactly one feature carrying the node's own label is redundant: its category
     * page would show a single feature named like the category, so the feature is hoisted to the
     * parent level instead.
     */
    private fun isCollapsibleNode(node: CategoryNode): Boolean {
        if (node.children.isNotEmpty()) return false
        if (node.featureKeys.size != 1) return false
        val featureKey = node.featureKeys.single()
        val feature = featureByKey[featureKey] ?: return false
        return node.label == feature.label
    }

    private fun getCollapsedFeatureKeys(path: String): List<String> {
        val nodes =
            if (path.isEmpty()) {
                rootNodes
            } else {
                val node = resolveNode(path) ?: return emptyList()
                node.children
            }
        return nodes.filter { isCollapsibleNode(it) }.flatMap { it.featureKeys }
    }

    private fun toCategoryUiState(node: CategoryNode): CategoryUiState {
        val isLeaf = node.children.isEmpty()
        val allKeysInSubtree = collectFeatureKeys(node)
        val enabledInSubtree = allKeysInSubtree.count { isFeatureUiEnabled(it) }

        return CategoryUiState(
            name = node.name,
            fullPath = node.fullPath,
            depth = node.depth,
            label = node.label.ifBlank { node.name },
            uiOrder = node.uiOrder,
            featureKeys = node.featureKeys,
            children =
                node.children.sortedWith(categoryNodeComparator).map { toCategoryUiState(it) },
            isLeaf = isLeaf,
            enabledCount = enabledInSubtree,
            totalFeatureCount = allKeysInSubtree.size,
        )
    }

    private val categoryNodeComparator =
        compareByDescending<CategoryNode> { collectFeatureKeys(it).size }
            .thenBy { it.uiOrder }
            .thenBy { node -> node.label.ifBlank { node.name } }

    private fun collectFeatureKeys(node: CategoryNode): List<String> {
        val result = mutableListOf<String>()
        result.addAll(node.featureKeys)
        node.children.forEach { result.addAll(collectFeatureKeys(it)) }
        return result
    }

    private fun resolveNode(fullPath: String): CategoryNode? {
        if (fullPath.isEmpty()) return null

        val segments = fullPath.split("/")
        var currentList = rootNodes
        for (segment in segments) {
            val node = currentList.find { it.name == segment } ?: return null
            if (segment == segments.last()) return node
            currentList = node.children
        }
        return null
    }

    // ───── Internal: feature computation ─────

    internal fun featuresAt(path: String, searching: Boolean): List<FeatureItemUiState> {
        val keyword = if (searching) searchQuery.trim() else ""
        if (searching && keyword.isBlank()) return emptyList()

        if (keyword.isNotBlank()) {
            val ranked = FeatureSearch.rank(allFeatures.map {
                FeatureSearch.Entry(it.key, it.label, it.desc, it.order)
            }, keyword)
            return ranked.mapNotNull(featureByKey::get).map(::toFeatureItemUiState)
        }

        // Normal mode: features whose categoryPath matches the current path,
        // plus features collapsed in from redundant child nodes.
        val collapsedKeys = getCollapsedFeatureKeys(path)
        val explicitFeatures =
            if (path.isEmpty()) {
                emptyList()
            } else {
                allFeatures.filter { feature ->
                    feature.categoryPath.joinToString("/") == path
                }
            }

        val collapsedFeatures = collapsedKeys.mapNotNull { key -> featureByKey[key] }
        val allVisibleFeatures =
            (explicitFeatures + collapsedFeatures).distinctBy { it.key }.sortedBy { it.order }

        return allVisibleFeatures.map { feature -> toFeatureItemUiState(feature) }
    }

    private fun toFeatureItemUiState(feature: SettingFeature): FeatureItemUiState {
        val initReady = FeatureCatalog.isInitReady(feature.key)
        return FeatureItemUiState(
            key = feature.key,
            feature = feature,
            enabled = initReady && effectiveBoolean(feature.key),
            hasPending = hasPendingFor(feature),
            optionGroups = feature.optionGroups,
            optionValues = feature.optionGroups.associate { it.key to currentOptionValue(it) },
            sliders =
                feature.sliders.map { field ->
                    FeatureSliderUiState(
                        key = field.key,
                        label = field.label,
                        min = field.min,
                        max = field.max,
                        step = field.step,
                        suffix = field.suffix,
                        value =
                            effectiveInt(field.key, field.defaultValue)
                                .coerceIn(field.min, field.max),
                    )
                },
            textAreas =
                feature.textAreas.map { area ->
                    TextAreaUiState(
                        key = area.key,
                        label = area.label,
                        placeholder = area.placeholder,
                        value = effectiveString(area.key),
                        isPngIcon = area.isPngIcon,
                        isColor = area.isColor,
                        isContactPicker = area.isContactPicker,
                    )
                },
            uiType = feature.uiType,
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

    private fun effectiveInt(key: String, fallback: Int = 0): Int {
        return editSession.int(key, fallback)
    }

    private fun effectiveString(key: String): String {
        return editSession.string(key)
    }

    private fun currentOptionValue(group: FeatureOptionGroup): Int {
        val baseValue = group.normalizeValue(effectiveInt(group.key, group.fallbackValue))
        return if (group.isMulti) {
            baseValue
        } else {
            group.options.firstOrNull { it.value == baseValue }?.value ?: group.fallbackValue
        }
    }
}

private object CategoryTreeBuilder {

    class TreeNode {

        var pathSegment: String = ""
        var fullPath: String = ""
        var depth: Int = 0
        var label: String = ""
        var uiOrder: Int = 1000
        val children: MutableList<TreeNode> = mutableListOf()
        val featureKeys: MutableList<String> = mutableListOf()
    }

    fun buildCategoryTree(features: List<SettingFeature>): List<CategoryNode> {
        val root = TreeNode()

        for (feat in features) {
            var current = root
            for (i in feat.categoryPath.indices) {
                val segment = feat.categoryPath[i]
                val isLast = i == feat.categoryPath.lastIndex
                val existing = current.children.find { it.pathSegment == segment }
                val node =
                    existing
                        ?: TreeNode()
                            .apply {
                                pathSegment = segment
                                fullPath =
                                    if (current == root) segment else "${current.fullPath}/$segment"
                                depth = i
                                label = segment
                            }
                            .also { current.children.add(it) }
                if (isLast) {
                    node.featureKeys.add(feat.key)
                    node.uiOrder = feat.order
                }
                current = node
            }
        }

        fun sortTree(node: TreeNode) {
            node.children.sortWith(compareBy<TreeNode> { it.depth }.thenBy { it.uiOrder })
            node.children.forEach { sortTree(it) }
        }
        sortTree(root)

        fun toCategoryNode(node: TreeNode): CategoryNode {
            return CategoryNode(
                name = node.pathSegment,
                fullPath = node.fullPath,
                depth = node.depth,
                label = node.label,
                uiOrder = node.uiOrder,
                featureKeys = node.featureKeys,
                children = node.children.map { toCategoryNode(it) },
            )
        }

        return root.children.map { toCategoryNode(it) }
    }
}
