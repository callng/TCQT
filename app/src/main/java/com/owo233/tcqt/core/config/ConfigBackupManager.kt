package com.owo233.tcqt.core.config

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.log.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ConfigBackupManager {

    private const val BACKUP_MARKER = "TCQT_CONFIG_BACKUP"
    private const val BACKUP_VERSION = 1
    private const val KEY_BACKUP_DIRECTORY_URI = "backup_directory_uri"

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
        allowStructuredMapKeys = false
        coerceInputValues = false
        useArrayPolymorphism = false
    }

    private fun writableDirectory(context: Context, uri: Uri): DocumentFile? {
        return try {
            if (!DocumentsContract.isTreeUri(uri)) return null
            DocumentFile.fromTreeUri(context, uri)?.takeIf { it.isDirectory && it.canWrite() }
        } catch (e: Exception) {
            Log.w("Backup directory URI invalid", e)
            null
        }
    }

    @Serializable
    private data class BackupData(
        val marker: String = BACKUP_MARKER,
        val version: Int = BACKUP_VERSION,
        val timestamp: Long = System.currentTimeMillis(),
        val moduleName: String = TCQTBuild.APP_NAME,
        val moduleVersion: String = TCQTBuild.VER_NAME,
        val settings: List<SettingItem>
    )

    @Serializable
    private data class SettingItem(
        val key: String,
        val type: String,
        val value: String
    )

    sealed interface Result {
        data object ChooseDirectory : Result
        data object InvalidDirectory : Result
        data object BackedUp : Result
        data object BackupFailed : Result
        data class Restored(val count: Int, val settings: Map<String, Any>) : Result
        data object InvalidFile : Result
        data object VersionMismatch : Result
        data class RestoreFailed(val exception: Exception) : Result
    }

    fun generateBackupFileName(): String {

        val timestamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault()).format(Date())
        return "${TCQTBuild.APP_NAME}_Backup_$timestamp.json"
    }

    fun backup(context: Context, selected: Uri? = null, flags: Int = 0): Result {
        return try {
            val directory = selected ?: TCQTSetting.getRawString(KEY_BACKUP_DIRECTORY_URI)
                .takeIf(String::isNotBlank)?.toUri() ?: return Result.ChooseDirectory
            val tree = writableDirectory(context, directory)
                ?: return if (selected == null) Result.ChooseDirectory else Result.InvalidDirectory
            if (selected != null) {
                runCatching { context.contentResolver.takePersistableUriPermission(selected, flags) }
                    .onFailure { Log.w("Failed to persist backup directory permission", it) }
            }

            val fileName = generateBackupFileName()
            val definitions = TCQTSetting.settingMap
            val settings = TCQTSetting.snapshot(definitions).mapNotNull { (key, value) ->
                val setting = definitions.getValue(key)
                if (value == setting.default) null else SettingItem(key, setting.type.name, value.toString())
            }
            val bytes = json.encodeToString(BackupData(settings = settings)).toByteArray(Charsets.UTF_8)
            check(bytes.size <= ConfigRestorePlan.MAX_BYTES) { "Backup too large" }
            val file = checkNotNull(tree.createFile("application/json", fileName)) { "Cannot create backup" }
            checkNotNull(context.contentResolver.openOutputStream(file.uri, "wt")) { "Cannot open backup" }
                .use { it.write(bytes) }
            if (selected != null) {
                runCatching { TCQTSetting.putRawString(KEY_BACKUP_DIRECTORY_URI, selected.toString()) }
                    .onFailure { Log.w("Failed to remember backup directory", it) }
            }
            Log.d("Backup successful: ${settings.size} settings saved to $fileName")
            Result.BackedUp
        } catch (e: Exception) {
            Log.e("Backup to directory failed", e)
            Result.BackupFailed
        }
    }

    fun restoreConfig(context: Context, uri: Uri): Result {
        return try {
            val jsonStr = context.contentResolver.openInputStream(uri)?.use { input ->
                ConfigRestorePlan.read(input)
            } ?: return Result.InvalidFile
            val definitions = TCQTSetting.settingMap
            val plan = ConfigRestorePlan.decode(jsonStr, definitions)
            val settings = TCQTSetting.snapshot(definitions, plan.values)
            TCQTSetting.restore(plan)
            Result.Restored(plan.values.size, settings)
        } catch (_: ConfigRestorePlan.VersionMismatch) {
            Result.VersionMismatch
        } catch (_: IllegalArgumentException) {
            Result.InvalidFile
        } catch (e: Exception) {
            Log.e("Restore failed", e)
            Result.RestoreFailed(e)
        }
    }
}
