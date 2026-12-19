package com.owo233.tcqt.features.advanced

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.core.action.ActionProcess
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.PlatformTools
import com.owo233.tcqt.core.env.isFlagEnabled
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.reflect.findMethod
import java.util.regex.Pattern

@RegisterAction(processes = [ActionProcess.ALL])
object FxxkQQBrowser : Feature(
    key = "fxxk_qq_browser",
    name = "去你大爷的QQ浏览器",
    desc = "在宿主内访问网页时，强制使用系统默认浏览器打开，而非使用内置浏览器。",
) {

    private val options by multiIntOption(
        settingKey = "options",
        name = "额外选项",
        defaultValue = 0,
        options = listOf("不强制默认浏览器"),
    )

    override fun install() {
        hookExecStartActivity()
    }

    private fun hookExecStartActivity() {
        Instrumentation::class.java.findMethod {
            name = "execStartActivity"
            paramTypes(
                context, IBinder::class.java, IBinder::class.java,
                Activity::class.java, Intent::class.java, int, bundle
            )
        }.hookBefore { param ->
            val intent = param.args.getOrNull(4) as? Intent ?: return@hookBefore
            val url = intent.getStringExtra("url") ?: return@hookBefore

            if (!shouldHijack(intent, url)) {
                return@hookBefore
            }

            if (options.isFlagEnabled(OPTION_USE_CHOOSER)) {
                val who = param.args.getOrNull(0) as? Context
                openWithChooser(who, url)
            } else {
                openWithCustomTabs(url)
            }
            param.result = null
        }
    }

    private fun shouldHijack(intent: Intent, url: String): Boolean {
        if (!URL_PATTERN.matcher(url.lowercase()).matches()) return false
        if (PlatformTools.isHostWhitelisted(url)) return false

        val shortName = intent.component?.shortClassName ?: return false
        return shortName.contains("QQBrowserActivity")
    }

    private fun openWithCustomTabs(rawUrl: String) {
        val uri = rawUrl.toWebUri()

        val customTabsIntent = CustomTabsIntent.Builder()
            .setColorScheme(
                if (HookEnv.isNightMode())
                    CustomTabsIntent.COLOR_SCHEME_DARK
                else
                    CustomTabsIntent.COLOR_SCHEME_LIGHT
            )
            .setShowTitle(true)
            .build()

        customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        customTabsIntent.launchUrl(HookEnv.application, uri)
    }

    private fun openWithChooser(who: Context?, rawUrl: String) {
        val uri = rawUrl.toWebUri()
        val launchContext = (who as? Activity) ?: HookEnv.application
        val targetIntents = resolveTargetIntents(launchContext.packageManager, uri)
        val chooser = if (targetIntents.isNotEmpty()) {
            Intent.createChooser(targetIntents.first(), null).apply {
                if (targetIntents.size > 1) {
                    putExtra(
                        Intent.EXTRA_ALTERNATE_INTENTS,
                        targetIntents.drop(1).toTypedArray(),
                    )
                }
            }
        } else {
            Intent.createChooser(
                Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE),
                null,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            chooser.putExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, false)
        }
        if (launchContext !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launchContext.startActivity(chooser)
    }

    private fun resolveTargetIntents(packageManager: PackageManager, uri: Uri): List<Intent> {
        val specificIntent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.fromParts(uri.scheme ?: "https", "", null))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val hostPackage = HookEnv.hostAppPackageName
        val seen = LinkedHashSet<ComponentName>()
        val targets = mutableListOf<Intent>()

        for (info in queryActivities(packageManager, specificIntent) + queryActivities(packageManager, browserIntent)) {
            val activityInfo = info.activityInfo ?: continue
            if (!activityInfo.exported || activityInfo.packageName == hostPackage) continue
            val component = ComponentName(activityInfo.packageName, activityInfo.name)
            if (!seen.add(component)) continue
            targets += Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                this.component = component
            }
        }
        return targets
    }

    private fun queryActivities(packageManager: PackageManager, intent: Intent): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
    }

    private fun String.toWebUri(): Uri {
        return if (startsWith("http://") || startsWith("https://")) {
            toUri()
        } else {
            "http://$this".toUri()
        }
    }

    private const val OPTION_USE_CHOOSER = 0

    private val URL_PATTERN = Pattern.compile(
        "^(https?|ftp)://[^\\s/$.?#].[^\\s]*$|^www\\.[^.]+\\.[^.]+$|^[^.]+\\.[^.]+$"
    )
}
