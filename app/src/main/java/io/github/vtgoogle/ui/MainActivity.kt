package io.github.vtgoogle.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.github.vtgoogle.BuildConfig
import io.github.vtgoogle.R
import io.github.vtgoogle.config.PrefsStore
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.databinding.ActivityMainBinding
import io.github.vtgoogle.dex.UpSlideSignatureResolver
import io.github.vtgoogle.dex.UpSlideSignatures
import io.github.vtgoogle.xposed.ModuleStatus
import java.io.File
import java.util.concurrent.Executors

/**
 * Lightweight Material 3 settings and diagnostics activity for VTGOOGLE.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsStore

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var hookStatuses: Map<String, Boolean> = emptyMap()
    private var upSlideSignatures: UpSlideSignatures? = null
    private var upSlideVersionLabel: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsStore(this)
        binding.topAppBar.subtitle = "v${BuildConfig.VERSION_NAME}"

        bindStatusCard()
        bindControls()
        runBackgroundDiagnostics()
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdownNow()
    }

    private fun bindStatusCard() {
        val active = ModuleStatus.isModuleActive()
        val activeVer = ModuleStatus.getActiveVersion().ifEmpty { BuildConfig.VERSION_NAME }

        if (active) {
            binding.statusTitle.setText(R.string.status_active_title)
            binding.statusSubtitle.text = getString(R.string.status_active_subtitle, activeVer)
            binding.statusCard.setCardBackgroundColor(getColor(R.color.status_active_bg))
            binding.statusTitle.setTextColor(getColor(R.color.status_active_fg))
        } else {
            binding.statusTitle.setText(R.string.status_inactive_title)
            binding.statusSubtitle.setText(R.string.status_inactive_subtitle)
            binding.statusCard.setCardBackgroundColor(getColor(R.color.status_inactive_bg))
            binding.statusTitle.setTextColor(getColor(R.color.status_inactive_fg))
        }

        binding.prefsWarningText.visibility =
            if (!prefs.isWorldReadableActive) View.VISIBLE else View.GONE

        binding.hooksHealthChip.setOnClickListener { showHookHealthDialog() }
        binding.upSlideChip.setOnClickListener { showUpSlideDialog() }
    }

    private fun bindControls() {
        // Power double-tap mode
        val initialMode = prefs.powerDoubleTapMode
        val initialBtnId = when (initialMode) {
            VtConfig.MODE_CUSTOM -> R.id.btnModeCustom
            VtConfig.MODE_OFF -> R.id.btnModeOff
            else -> R.id.btnModeWallet
        }
        binding.powerDoubleTapGroup.check(initialBtnId)
        updateCustomAppRow(initialMode)

        binding.powerDoubleTapGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnModeCustom -> VtConfig.MODE_CUSTOM
                R.id.btnModeOff -> VtConfig.MODE_OFF
                else -> VtConfig.MODE_WALLET
            }
            prefs.powerDoubleTapMode = mode
            updateCustomAppRow(mode)
        }

        binding.btnPickCustomApp.setOnClickListener { showCustomAppPicker() }

        // Switches
        binding.switchPowerGemini.isChecked = prefs.isPowerLongPressGeminiEnabled
        binding.switchPowerGemini.setOnCheckedChangeListener { _, isChecked ->
            prefs.isPowerLongPressGeminiEnabled = isChecked
        }

        binding.switchNavBarCts.isChecked = prefs.isNavBarCircleSearchEnabled
        binding.switchNavBarCts.setOnCheckedChangeListener { _, isChecked ->
            prefs.isNavBarCircleSearchEnabled = isChecked
            binding.settleDelaySlider.isEnabled = isChecked
        }

        val initialDelay = prefs.navBarSettleDelayMs
        binding.settleDelaySlider.value = initialDelay.toFloat()
        binding.settleDelaySlider.isEnabled = prefs.isNavBarCircleSearchEnabled
        binding.settleDelayText.text = getString(R.string.settle_delay_label, initialDelay)
        binding.settleDelaySlider.addOnChangeListener { _, value, _ ->
            val ms = value.toInt()
            binding.settleDelayText.text = getString(R.string.settle_delay_label, ms)
            prefs.navBarSettleDelayMs = ms
        }

        binding.switchFeatureRestore.isChecked = prefs.isFeatureRestoreEnabled
        binding.switchFeatureRestore.setOnCheckedChangeListener { _, isChecked ->
            prefs.isFeatureRestoreEnabled = isChecked
        }

        binding.switchSecIme.isChecked = prefs.isDisableSecImeEnabled
        binding.switchSecIme.setOnCheckedChangeListener { _, isChecked ->
            prefs.isDisableSecImeEnabled = isChecked
        }

        binding.switchFcmUnlock.isChecked = prefs.isUnlockFcmEnabled
        binding.switchFcmUnlock.setOnCheckedChangeListener { _, isChecked ->
            prefs.isUnlockFcmEnabled = isChecked
        }

        binding.switchLiveUpdates.isChecked = prefs.isUnlockLiveUpdatesEnabled
        binding.switchLiveUpdates.setOnCheckedChangeListener { _, isChecked ->
            prefs.isUnlockLiveUpdatesEnabled = isChecked
        }

        binding.switchAndroidAuto.isChecked = prefs.isAndroidAutoHandshakeEnabled
        binding.switchAndroidAuto.setOnCheckedChangeListener { _, isChecked ->
            prefs.isAndroidAutoHandshakeEnabled = isChecked
        }

        binding.btnAuditLiveUpdates.setOnClickListener { runLiveUpdatesRootAudit() }
    }

    private fun updateCustomAppRow(mode: String) {
        val show = mode == VtConfig.MODE_CUSTOM
        binding.customAppRow.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            val pkg = prefs.powerDoubleTapCustomPkg
            if (pkg.isEmpty()) {
                binding.customAppLabel.setText(R.string.custom_app_none)
            } else {
                val appLabel = runCatching {
                    val ai = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(ai).toString()
                }.getOrDefault(pkg)
                binding.customAppLabel.text = getString(R.string.custom_app_selected, appLabel, pkg)
            }
        }
    }

    private fun runBackgroundDiagnostics() {
        ioExecutor.execute {
            val pm = packageManager

            val hooksMap = LinkedHashMap<String, Boolean>()
            for (id in VtConfig.HookIds.ALL) {
                hooksMap[id] = pm.hasSystemFeature(VtConfig.HOOK_STATUS_FEATURE_PREFIX + id)
            }

            val hasCnGoogle = pm.hasSystemFeature(VtConfig.FEATURE_CN_GOOGLE)
            val hasGoogleExp = pm.hasSystemFeature(VtConfig.FEATURE_GOOGLE_EXPERIENCE)
            val hasCtxSearch = pm.hasSystemFeature(VtConfig.FEATURE_CONTEXTUAL_SEARCH)
            val hasGoogleApp = isPackageInstalled(pm, VtConfig.CONTEXTUAL_SEARCH_PACKAGE)
            val hasWallet = isPackageInstalled(pm, VtConfig.WALLET_PACKAGE)

            val upSlideInfo = runCatching {
                pm.getPackageInfo(VtConfig.UPSLIDE_PACKAGE, 0)
            }.getOrNull()

            val sigs = upSlideInfo?.applicationInfo?.sourceDir?.let { apkPath ->
                val cacheFile = File(cacheDir, "upslide_ui_sigs.properties")
                runCatching { UpSlideSignatureResolver.resolveWithCache(apkPath, cacheFile) }.getOrNull()
            }

            val declaredLiveUpdatesCount = LiveUpdatesPermissionHelper.findDeclaredPackages(pm).size

            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                hookStatuses = hooksMap
                upSlideSignatures = sigs
                upSlideVersionLabel = upSlideInfo?.versionName

                val activeHooks = hooksMap.values.count { it }
                binding.hooksHealthChip.text =
                    getString(R.string.status_hooks_chip, activeHooks, hooksMap.size)

                binding.upSlideChip.text = if (sigs != null) {
                    getString(R.string.status_upslide_chip, sigs.matchedCount, sigs.totalCount)
                } else {
                    getString(R.string.status_upslide_missing)
                }

                binding.envSummaryText.text = buildString {
                    appendLine("cn.google.services : ${if (hasCnGoogle) "PRESENT" else "REMOVED"}")
                    appendLine("GOOGLE_EXPERIENCE  : $hasGoogleExp")
                    appendLine("CONTEXTUAL_SEARCH  : $hasCtxSearch")
                    appendLine("Google App         : ${if (hasGoogleApp) "installed" else "missing"}")
                    append("Google Wallet      : ${if (hasWallet) "installed" else "missing"}")
                }

                binding.liveUpdatesAuditText.text =
                    getString(R.string.live_updates_audit_idle, declaredLiveUpdatesCount)
            }
        }
    }

    private fun runLiveUpdatesRootAudit() {
        binding.btnAuditLiveUpdates.isEnabled = false
        ioExecutor.execute {
            val result = LiveUpdatesPermissionHelper.auditWithRoot(packageManager)
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                binding.btnAuditLiveUpdates.isEnabled = true

                if (!result.rootAvailable) {
                    Snackbar.make(binding.root, R.string.root_unavailable, Snackbar.LENGTH_LONG).show()
                    return@post
                }

                binding.liveUpdatesAuditText.text = getString(
                    R.string.live_updates_audit_result,
                    result.totalChecked,
                    result.allowedCount,
                    result.ignoredApps.size
                )

                if (result.ignoredApps.isEmpty()) {
                    Snackbar.make(
                        binding.root,
                        getString(R.string.live_updates_all_allowed, result.totalChecked),
                        Snackbar.LENGTH_SHORT
                    ).show()
                    return@post
                }

                val previewList = result.ignoredApps.joinToString("\n") { "• ${it.label} (${it.packageName})" }
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.live_updates_fix_confirm_title)
                    .setMessage(
                        getString(
                            R.string.live_updates_fix_confirm_msg,
                            result.ignoredApps.size,
                            previewList
                        )
                    )
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.live_updates_fix_action) { _, _ ->
                        applyLiveUpdatesFix(result.ignoredApps.map { it.packageName })
                    }
                    .show()
            }
        }
    }

    private fun applyLiveUpdatesFix(packages: List<String>) {
        binding.btnAuditLiveUpdates.isEnabled = false
        ioExecutor.execute {
            val ok = LiveUpdatesPermissionHelper.allowPackagesWithRoot(packages)
            val refreshed = LiveUpdatesPermissionHelper.auditWithRoot(packageManager)
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                binding.btnAuditLiveUpdates.isEnabled = true
                if (!ok) {
                    Snackbar.make(binding.root, R.string.root_unavailable, Snackbar.LENGTH_LONG).show()
                    return@post
                }
                binding.liveUpdatesAuditText.text = getString(
                    R.string.live_updates_audit_result,
                    refreshed.totalChecked,
                    refreshed.allowedCount,
                    refreshed.ignoredApps.size
                )
                val remaining = refreshed.ignoredApps.size
                val message = if (remaining == 0) {
                    getString(R.string.live_updates_fix_done, packages.size)
                } else {
                    val fixedCount = (packages.size - remaining).coerceAtLeast(0)
                    getString(R.string.live_updates_fix_partial, fixedCount, remaining)
                }
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun showCustomAppPicker() {
        ioExecutor.execute {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val apps = resolved
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    val label = ri.loadLabel(packageManager).toString()
                    pkg to label
                }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }

            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                val labels = apps.map { "${it.second}\n(${it.first})" }.toTypedArray()
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_pick_app_title)
                    .setItems(labels) { _, which ->
                        val (pkg, _) = apps[which]
                        prefs.powerDoubleTapCustomPkg = pkg
                        updateCustomAppRow(prefs.powerDoubleTapMode)
                    }
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show()
            }
        }
    }

    private fun showHookHealthDialog() {
        val message = if (hookStatuses.isEmpty()) {
            getString(R.string.env_checking)
        } else {
            hookStatuses.entries.joinToString("\n") { (id, ok) ->
                val badge = if (ok) "[OK]" else "[--]"
                "$badge $id"
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_hooks_title)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_close, null)
            .show()
    }

    private fun showUpSlideDialog() {
        val sigs = upSlideSignatures
        val message = if (sigs == null) {
            getString(R.string.status_upslide_missing)
        } else {
            buildString {
                appendLine("UpSlide: ${upSlideVersionLabel ?: "unknown"} (${sigs.resolveTimeMs}ms, cached=${sigs.fromCache})")
                appendLine("Matched: ${sigs.matchedCount}/${sigs.totalCount}")
                appendLine()
                appendLine("longClickRunnable: ${sigs.longClickRunnableClass}")
                appendLine("fallbackRunnable: ${sigs.fallbackRunnableClass}")
                appendLine("copilotEventProcess: ${sigs.copilotEventProcessClass}#${sigs.setInCopilotProcessMethod}")
                appendLine("sideSlideProcess: ${sigs.sideSlideProcessClass}#${sigs.sideSlideTrueMethod}/${sigs.sideSlideFalseMethod}")
                appendLine("launcherHelper: ${sigs.launcherHelperClass}#${sigs.launcherGetInstanceMethod},${sigs.cancelRecentAnimationMethod},${sigs.onSideSlipStatusChangedMethod}")
                appendLine("statusManager: ${sigs.statusManagerClass}#${sigs.isTriggerCopilotSwitchOnMethod}")
                append("circleSearchUtils: ${sigs.circleSearchUtilsClass}#${sigs.isCircleSearchEnabledMethod}")
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_upslide_title)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_close, null)
            .show()
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            pm.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }
}
