package com.owo233.tcqt.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.owo233.tcqt.core.config.ConfigBackupManager.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ViewModel 持有任务和待消费结果，Activity 重建后可接续显示结果。 */
internal class SettingsTransfer(
    private val scope: CoroutineScope,
    private val onRestore: (Map<String, Any>) -> Unit,
) {
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<Result?>(null)
        private set

    fun start(operation: () -> Result): Job? {
        if (busy || result != null) return null
        busy = true
        return scope.launch {
            try {
                val completed = withContext(Dispatchers.IO) { operation() }
                if (completed is Result.Restored) onRestore(completed.settings)
                result = completed
            } finally {
                busy = false
            }
        }
    }

    fun takeResult(): Result? = result.also { result = null }
}
