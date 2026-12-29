package com.owo233.tcqt.loader.validation

import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import com.owo233.tcqt.ui.settings.SettingsPage
import com.owo233.tcqt.ui.settings.SettingsRoute
import com.owo233.tcqt.ui.settings.SettingsSearchState
import com.owo233.tcqt.ui.settings.SettingsTab
import com.owo233.tcqt.ui.settings.SettingsTabs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.nav.core.NavBackStack

@RequiresApi(31)
private suspend fun ComponentActivity.measureFrames(name: String, run: suspend () -> Unit) {
    val thread = HandlerThread("SettingsFrames").apply { start() }
    val handler = Handler(thread.looper)
    val frames = StringBuilder("vsync,total,deadline,layout,draw,gpu,dropped\n")
    val listener = Window.OnFrameMetricsAvailableListener { _, frame, dropped ->
        frames.append(frame.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)).append(',')
            .append(frame.getMetric(FrameMetrics.TOTAL_DURATION)).append(',')
            .append(frame.getMetric(FrameMetrics.DEADLINE)).append(',')
            .append(frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)).append(',')
            .append(frame.getMetric(FrameMetrics.DRAW_DURATION)).append(',')
            .append(frame.getMetric(FrameMetrics.GPU_DURATION)).append(',')
            .append(dropped).append('\n')
    }
    window.addOnFrameMetricsAvailableListener(listener, handler)
    try {
        delay(1500)
        run()
    } finally {
        window.removeOnFrameMetricsAvailableListener(listener)
        thread.quitSafely()
    }
    withContext(Dispatchers.IO) {
        thread.join()
        checkNotNull(getExternalFilesDir(null)).resolve("$name-frames.csv").writeText(frames.toString())
    }
}

@RequiresApi(31)
internal suspend fun ComponentActivity.measureSearchFrames(
    stack: NavBackStack,
    search: SettingsSearchState,
    events: StringBuilder,
) {
    measureFrames("search") {
        repeat(5) {
            events.appendLine("${System.nanoTime()},open")
            search.enter(stack.last() as SettingsRoute)
            delay(1550)
            events.appendLine("${System.nanoTime()},close")
            search.exit()
            delay(1050)
        }

        events.appendLine("${System.nanoTime()},cancel")
        search.enter(stack.last() as SettingsRoute)
        delay(90)
        onBackPressedDispatcher.onBackPressed()
        delay(600)
        events.appendLine("${System.nanoTime()},cancelled=${!search.active && stack.size == 1}")

        val directory = SettingsRoute(key = "聊天")
        events.appendLine("${System.nanoTime()},directory")
        stack.add(directory)
        delay(740)
        events.appendLine("${System.nanoTime()},category")
        search.enter(directory)
        delay(840)
        search.update("预览")
        delay(120)
        events.appendLine("${System.nanoTime()},detail")
        stack.add(SettingsRoute(SettingsPage.Feature, "preview"))
        delay(800)
        events.appendLine("${System.nanoTime()},back")
        onBackPressedDispatcher.onBackPressed()
        delay(800)
        val retained = stack.last() == directory && search.session?.owner == directory && search.query == "预览"
        events.appendLine("${System.nanoTime()},retained=$retained")
        onBackPressedDispatcher.onBackPressed()
        delay(480)
        events.appendLine("${System.nanoTime()},closed=${!search.active && stack.last() == directory}")
    }
    withContext(Dispatchers.IO) {
        checkNotNull(getExternalFilesDir(null)).resolve("search-events.csv").writeText(events.toString())
    }
}

/** Measure every directed pair on the synthetic settings pages, without changing any preferences. */
@RequiresApi(31)
internal suspend fun ComponentActivity.measureTabFrames(tabs: SettingsTabs) {
    val pager = tabs.pager
    val starts = StringBuilder("start,target,settled,offset,immediate,indicator\n")
    val sequence = listOf(
        SettingsTab.General, SettingsTab.About, SettingsTab.Features,
        SettingsTab.About, SettingsTab.General, SettingsTab.Features,
    )
    measureFrames("tab") {
        repeat(4) {
            for (tab in sequence) {
                starts.append(System.nanoTime()).append(',').append(tab.name)
                tabs.select(tab.ordinal)
                val immediate = tabs.selected
                delay(800)
                starts.append(',').append(SettingsTab.entries[pager.settledPage].name)
                    .append(',').append(pager.currentPageOffsetFraction)
                    .append(',').append(SettingsTab.entries[immediate].name)
                    .append(',').append(SettingsTab.entries[tabs.selected].name).append('\n')
            }
        }
        // Check interrupted animations and back separately from the six measured directions.
        for (tab in listOf(SettingsTab.About, SettingsTab.Features, SettingsTab.General)) {
            tabs.select(tab.ordinal)
            delay(80)
        }
        delay(700)
        val interrupted = pager.settledPage
        onBackPressedDispatcher.onBackPressed()
        delay(800)
        withContext(Dispatchers.IO) {
            val output = checkNotNull(getExternalFilesDir(null))
            output.resolve("tab-starts.csv").writeText(starts.toString())
            output.resolve("tab-checks.txt").writeText(
                "rapid=${SettingsTab.entries[interrupted]} back=${SettingsTab.entries[pager.settledPage]}\n",
            )
        }
    }
}
