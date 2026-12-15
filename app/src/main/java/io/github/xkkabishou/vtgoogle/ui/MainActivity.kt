package io.github.xkkabishou.vtgoogle.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.github.xkkabishou.vtgoogle.BuildConfig
import io.github.xkkabishou.vtgoogle.R
import io.github.xkkabishou.vtgoogle.config.FcmExclusionPolicy
import io.github.xkkabishou.vtgoogle.config.GmsPowerPolicy
import io.github.xkkabishou.vtgoogle.config.PrefsStore
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.databinding.ActivityMainBinding
import io.github.xkkabishou.vtgoogle.dex.UpSlideSignatureResolver
import io.github.xkkabishou.vtgoogle.dex.UpSlideSignatures
import io.github.xkkabishou.vtgoogle.walletpass.PassHistoryStore
import io.github.xkkabishou.vtgoogle.walletpass.PassImageAnalyzer
import io.github.xkkabishou.vtgoogle.walletpass.PassImportActivity
import io.github.xkkabishou.vtgoogle.walletpass.TripNotificationListenerService
import io.github.xkkabishou.vtgoogle.walletpass.WalletPassImporter
import io.github.xkkabishou.vtgoogle.xposed.ModuleStatus
import java.io.File
import java.util.concurrent.Executors

/** VTGOOGLE 的设置与模块状态检查页面。 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsStore

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var hookStatuses: Map<String, Boolean> = emptyMap()
    private var upSlideSignatures: UpSlideSignatures? = null
    private var upSlideVersionLabel: String? = null
    private var detectedVivoPushCount: Int = 0
    private var isUpdatingGmsPowerSwitch: Boolean = false
    private var gmsPowerLiveState: GmsPowerHelper.LiveState? = null

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                startActivity(
                    Intent(this, PassImportActivity::class.java)
                        .putExtra(PassImportActivity.EXTRA_IMAGE_URI, uri)
                )
            }
        }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            refreshWalletPassStatus()
        }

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

    override fun onResume() {
        super.onResume()
        refreshWalletPassStatus()
        refreshGmsPowerLiveStateAsync()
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
        // 配置电源键双击操作。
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

        // 绑定各项功能开关。
        binding.switchPowerGemini.isChecked = prefs.isPowerLongPressGeminiEnabled
        binding.switchPowerGemini.setOnCheckedChangeListener { _, isChecked ->
            prefs.isPowerLongPressGeminiEnabled = isChecked
        }
        binding.btnDefaultAssistant.setOnClickListener { openDefaultAssistantSettings() }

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
        binding.fcmExclusionContainer.visibility =
            if (prefs.isUnlockFcmEnabled) View.VISIBLE else View.GONE
        binding.switchFcmUnlock.setOnCheckedChangeListener { _, isChecked ->
            prefs.isUnlockFcmEnabled = isChecked
            binding.fcmExclusionContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        binding.switchFcmExcludeVivoPush.isChecked = prefs.isFcmExcludeVivoPushEnabled
        binding.switchFcmExcludeVivoPush.setOnCheckedChangeListener { _, isChecked ->
            prefs.isFcmExcludeVivoPushEnabled = isChecked
        }
        binding.btnManageFcmExclusions.setOnClickListener { showFcmExclusionDialog() }

        binding.switchLiveUpdates.isChecked = prefs.isUnlockLiveUpdatesEnabled
        binding.switchLiveUpdates.setOnCheckedChangeListener { _, isChecked ->
            prefs.isUnlockLiveUpdatesEnabled = isChecked
        }

        binding.switchAndroidAuto.isChecked = prefs.isAndroidAutoHandshakeEnabled
        binding.switchAndroidAuto.setOnCheckedChangeListener { _, isChecked ->
            prefs.isAndroidAutoHandshakeEnabled = isChecked
        }

        binding.switchHideAbeNotifications.isChecked = prefs.isHideAbeNotificationsEnabled
        binding.switchHideAbeNotifications.setOnCheckedChangeListener { _, isChecked ->
            prefs.isHideAbeNotificationsEnabled = isChecked
        }

        binding.switchBlockQqDozeRestore.isChecked = prefs.blockQqDozeRestore
        binding.switchBlockQqDozeRestore.setOnCheckedChangeListener { _, enabled ->
            prefs.blockQqDozeRestore = enabled
        }

        binding.btnAuditLiveUpdates.setOnClickListener { runLiveUpdatesRootAudit() }

        // 绑定行程卡券导入入口。
        binding.switchWalletPassNotif.isChecked = prefs.isWalletPassNotifAutoEnabled
        binding.switchWalletPassNotif.setOnCheckedChangeListener { _, isChecked ->
            prefs.isWalletPassNotifAutoEnabled = isChecked
            if (isChecked) {
                requestPostNotificationsIfNeeded()
                if (!TripNotificationListenerService.isEnabled(this)) {
                    showNotificationAccessDialog()
                }
            }
            refreshWalletPassStatus()
        }

        binding.switchWalletPassScreenshot.isChecked = prefs.isWalletPassScreenshotAutoEnabled
        binding.switchWalletPassScreenshot.setOnCheckedChangeListener { _, isChecked ->
            prefs.isWalletPassScreenshotAutoEnabled = isChecked
            if (isChecked) {
                requestPostNotificationsIfNeeded()
                requestPhotoPermissionIfNeeded()
                PassImageAnalyzer.ensureModulesInstalled(this)
                if (!TripNotificationListenerService.isEnabled(this)) {
                    showNotificationAccessDialog()
                }
            }
            refreshWalletPassStatus()
        }

        binding.btnImportScreenshot.setOnClickListener {
            PassImageAnalyzer.ensureModulesInstalled(this)
            pickImageLauncher.launch("image/*")
        }

        binding.btnImportPasteText.setOnClickListener { showPasteSmsDialog() }
        binding.btnRecentPasses.setOnClickListener { showRecentPassesDialog() }
        refreshWalletPassStatus()

        // 读取并展示后台省电状态。
        updateGmsPowerSwitchState(prefs.isGmsPowerSaverEnabled)
        binding.switchGmsPowerSaver.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingGmsPowerSwitch) return@setOnCheckedChangeListener
            val targetGroups = if (isChecked) {
                prefs.gmsPowerEnabledGroups.ifEmpty {
                    GmsPowerPolicy.ALL_GROUP_IDS.also { prefs.gmsPowerEnabledGroups = it }
                }
            } else {
                prefs.gmsPowerEnabledGroups
            }
            applyGmsPowerChanges(enabled = isChecked, groups = targetGroups, revertOnFailure = true)
        }
        binding.btnSelectGmsPowerGroups.setOnClickListener { showGmsPowerGroupsDialog() }
        binding.btnReapplyGmsPower.setOnClickListener {
            val targetGroups = prefs.gmsPowerEnabledGroups.ifEmpty {
                GmsPowerPolicy.ALL_GROUP_IDS.also { prefs.gmsPowerEnabledGroups = it }
            }
            applyGmsPowerChanges(enabled = true, groups = targetGroups, revertOnFailure = false)
        }
        refreshGmsPowerUi()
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
            val vivoPushPkgs = queryReceiverPackages(pm, FcmExclusionPolicy.ACTION_VIVO_PUSH_RECEIVE)
            val gmsPowerLive = GmsPowerHelper.inspectLiveState(this)

            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                hookStatuses = hooksMap
                upSlideSignatures = sigs
                upSlideVersionLabel = upSlideInfo?.versionName
                detectedVivoPushCount = vivoPushPkgs.size
                gmsPowerLiveState = gmsPowerLive
                adoptExistingGmsPowerStateIfNeeded(gmsPowerLive)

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
                refreshFcmExclusionSummary()
                refreshGmsPowerUi()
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

    private fun refreshWalletPassStatus() {
        val notifOn = TripNotificationListenerService.isEnabled(this)
        val photoOn = TripNotificationListenerService.hasPhotoReadPermission(this)
        val onStr = getString(R.string.wallet_pass_perm_on)
        val offStr = getString(R.string.wallet_pass_perm_off)
        binding.walletPassStatusText.text = getString(
            R.string.wallet_pass_status_fmt,
            if (notifOn) onStr else offStr,
            if (photoOn) onStr else offStr
        )
        val historyCount = PassHistoryStore.list(this).size
        binding.btnRecentPasses.visibility = if (historyCount > 0) View.VISIBLE else View.GONE
        if (historyCount > 0) {
            binding.btnRecentPasses.text = getString(R.string.wallet_pass_btn_history, historyCount)
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestPhotoPermissionIfNeeded() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(perm)
        }
    }

    /** 国行系统隐藏了默认数字助理入口，这里直接打开系统的助理角色选择页。 */
    private fun openDefaultAssistantSettings() {
        val opened = listOf(
            Settings.ACTION_VOICE_INPUT_SETTINGS,
            Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
        ).any { action -> runCatching { startActivity(Intent(action)) }.isSuccess }
        if (!opened) {
            Snackbar.make(binding.root, R.string.default_assistant_open_failed, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun showNotificationAccessDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_perm_notif_title)
            .setMessage(R.string.wallet_pass_perm_notif_msg)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.wallet_pass_perm_go_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .show()
    }

    private fun showPasteSmsDialog() {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            hint = getString(R.string.wallet_pass_paste_hint)
            minLines = 4
            maxLines = 8
        }
        val container = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_paste_title)
            .setView(container)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.wallet_pass_paste_confirm) { _, _ ->
                val text = input.text?.toString().orEmpty()
                if (text.isNotBlank()) {
                    startActivity(
                        Intent(this, PassImportActivity::class.java)
                            .putExtra(PassImportActivity.EXTRA_RAW_TEXT, text)
                    )
                }
            }
            .show()
    }

    private fun showRecentPassesDialog() {
        val items = PassHistoryStore.list(this)
        if (items.isEmpty()) {
            refreshWalletPassStatus()
            return
        }
        val labels = items.map { "${it.title}\n${it.subtitle}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_history_title)
            .setItems(labels) { _, which ->
                val entry = items[which]
                val file = File(File(cacheDir, "passes"), entry.pkpassFileName)
                if (!file.isFile || !WalletPassImporter.openInGoogleWallet(this, file)) {
                    Snackbar.make(binding.root, R.string.wallet_pass_open_failed, Snackbar.LENGTH_LONG).show()
                }
            }
            .setNeutralButton(R.string.wallet_pass_history_clear) { _, _ ->
                PassHistoryStore.clear(this)
                refreshWalletPassStatus()
            }
            .setPositiveButton(R.string.dialog_close, null)
            .show()
    }

    private fun refreshFcmExclusionSummary() {
        binding.fcmExcludeSummaryText.text = getString(
            R.string.fcm_exclude_summary_fmt,
            prefs.fcmExcludedPackages.size,
            detectedVivoPushCount
        )
    }

    private fun queryReceiverPackages(pm: PackageManager, action: String): Set<String> {
        val resolved = pm.queryBroadcastReceivers(
            Intent(action),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
        val result = LinkedHashSet<String>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg !in FcmExclusionPolicy.NEVER_EXCLUDE_PACKAGES) {
                result.add(pkg)
            }
        }
        return result
    }

    private fun showFcmExclusionDialog() {
        binding.btnManageFcmExclusions.isEnabled = false
        ioExecutor.execute {
            val pm = packageManager
            val savedExcluded = prefs.fcmExcludedPackages
            val fcmPkgs = queryReceiverPackages(pm, "com.google.android.c2dm.intent.RECEIVE")
            val vivoPushPkgs = queryReceiverPackages(pm, FcmExclusionPolicy.ACTION_VIVO_PUSH_RECEIVE)

            val candidateMap = LinkedHashMap<String, String>()
            val allCandidatePkgs = LinkedHashSet<String>().apply {
                addAll(fcmPkgs)
                for (pkg in savedExcluded) {
                    if (isPackageInstalled(pm, pkg)) {
                        add(pkg)
                    }
                }
                removeAll(FcmExclusionPolicy.NEVER_EXCLUDE_PACKAGES)
            }

            for (pkg in allCandidatePkgs) {
                val label = runCatching {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(pkg)
                candidateMap[pkg] = label
            }

            val sortedCandidates = candidateMap.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, String>> { it.key in savedExcluded }
                        .thenBy { it.value.lowercase() }
                )

            val installedCandidateSet = sortedCandidates.map { it.key }.toSet()
            val preservedUninstalled = savedExcluded.filterTo(LinkedHashSet()) {
                it !in installedCandidateSet && !isPackageInstalled(pm, it)
            }

            val labels = sortedCandidates.map { (pkg, label) ->
                val tag = if (pkg in vivoPushPkgs) " [VivoPush]" else ""
                "$label$tag\n($pkg)"
            }.toTypedArray()
            val checked = BooleanArray(sortedCandidates.size) { index ->
                sortedCandidates[index].key in savedExcluded
            }

            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                binding.btnManageFcmExclusions.isEnabled = true
                detectedVivoPushCount = vivoPushPkgs.size

                if (sortedCandidates.isEmpty()) {
                    Snackbar.make(binding.root, R.string.fcm_exclude_empty, Snackbar.LENGTH_SHORT).show()
                    return@post
                }

                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.fcm_exclude_dialog_title)
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setNeutralButton(R.string.fcm_exclude_reset_defaults) { _, _ ->
                        prefs.fcmExcludedPackages = FcmExclusionPolicy.DEFAULT_EXCLUDED_PACKAGES
                        refreshFcmExclusionSummary()
                        Snackbar.make(
                            binding.root,
                            getString(R.string.fcm_exclude_saved_toast, prefs.fcmExcludedPackages.size),
                            Snackbar.LENGTH_SHORT
                        ).show()
                    }
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.fcm_exclude_save) { _, _ ->
                        val updated = LinkedHashSet<String>(preservedUninstalled)
                        sortedCandidates.forEachIndexed { index, (pkg, _) ->
                            if (checked[index]) {
                                updated.add(pkg)
                            }
                        }
                        prefs.fcmExcludedPackages = updated
                        refreshFcmExclusionSummary()
                        Snackbar.make(
                            binding.root,
                            getString(R.string.fcm_exclude_saved_toast, updated.size),
                            Snackbar.LENGTH_SHORT
                        ).show()
                    }
                    .show()
            }
        }
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            pm.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    private fun refreshGmsPowerLiveStateAsync() {
        ioExecutor.execute {
            val live = GmsPowerHelper.inspectLiveState(this)
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                gmsPowerLiveState = live
                adoptExistingGmsPowerStateIfNeeded(live)
                refreshGmsPowerUi()
            }
        }
    }

    private fun adoptExistingGmsPowerStateIfNeeded(live: GmsPowerHelper.LiveState) {
        if (!prefs.hasGmsPowerSaverConfigured && live.fullyOptimizedGroupIds.isNotEmpty()) {
            prefs.gmsPowerEnabledGroups = live.fullyOptimizedGroupIds
            prefs.isGmsPowerSaverEnabled = true
            updateGmsPowerSwitchState(true)
        }
    }

    private fun updateGmsPowerSwitchState(checked: Boolean) {
        isUpdatingGmsPowerSwitch = true
        binding.switchGmsPowerSaver.isChecked = checked
        isUpdatingGmsPowerSwitch = false
    }

    private fun setGmsPowerControlsEnabled(enabled: Boolean) {
        binding.switchGmsPowerSaver.isEnabled = enabled
        binding.btnSelectGmsPowerGroups.isEnabled = enabled
        binding.btnReapplyGmsPower.isEnabled = enabled
    }

    private fun refreshGmsPowerUi() {
        val selected = prefs.gmsPowerEnabledGroups
        binding.btnSelectGmsPowerGroups.text = getString(
            R.string.gms_power_btn_select,
            selected.size,
            GmsPowerPolicy.GROUPS.size
        )

        val live = gmsPowerLiveState
        if (live == null) {
            binding.gmsPowerStatusText.setText(R.string.env_checking)
            return
        }
        if (!live.gmsInstalled) {
            binding.gmsPowerStatusText.setText(R.string.gms_power_status_missing)
            return
        }

        val enabled = prefs.isGmsPowerSaverEnabled
        updateGmsPowerSwitchState(enabled)

        if (enabled) {
            val drift = live.driftCountFor(selected)
            binding.gmsPowerStatusText.text = if (drift > 0) {
                getString(R.string.gms_power_status_drift, drift)
            } else {
                val guardStr = if (prefs.isGmsPowerBootGuardInstalled) {
                    getString(R.string.gms_power_guard_ready)
                } else {
                    getString(R.string.gms_power_guard_pending)
                }
                getString(
                    R.string.gms_power_status_applied,
                    live.disabledComponents,
                    live.totalComponents,
                    live.optimizedSettings,
                    live.totalSettings,
                    guardStr
                )
            }
        } else {
            binding.gmsPowerStatusText.text = getString(
                R.string.gms_power_status_off,
                live.disabledComponents,
                live.totalComponents,
                live.optimizedSettings,
                live.totalSettings
            )
        }
    }

    private fun applyGmsPowerChanges(
        enabled: Boolean,
        groups: Set<String>,
        revertOnFailure: Boolean
    ) {
        setGmsPowerControlsEnabled(false)
        ioExecutor.execute {
            val effectiveEnabled = enabled && groups.isNotEmpty()
            val result = GmsPowerHelper.applyWithRoot(effectiveEnabled, groups)
            val refreshed = GmsPowerHelper.inspectLiveState(this)
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                setGmsPowerControlsEnabled(true)
                gmsPowerLiveState = refreshed

                if (!result.rootAvailable || !result.success) {
                    if (revertOnFailure) {
                        updateGmsPowerSwitchState(prefs.isGmsPowerSaverEnabled)
                    }
                    Snackbar.make(binding.root, R.string.root_unavailable, Snackbar.LENGTH_LONG).show()
                    refreshGmsPowerUi()
                    return@post
                }

                prefs.gmsPowerEnabledGroups = groups
                prefs.isGmsPowerSaverEnabled = effectiveEnabled
                prefs.isGmsPowerBootGuardInstalled = result.bootGuardInstalled
                refreshGmsPowerUi()

                val msg = if (effectiveEnabled) {
                    getString(
                        R.string.gms_power_applied_toast,
                        refreshed.disabledComponents,
                        refreshed.optimizedSettings
                    )
                } else {
                    getString(R.string.gms_power_restored_toast)
                }
                Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun gmsPowerGroupStrings(groupId: String): Pair<Int, Int> {
        return when (groupId) {
            GmsPowerPolicy.GROUP_PERSONAL_SAFETY ->
                R.string.gms_power_group_personal_safety_title to R.string.gms_power_group_personal_safety_desc
            GmsPowerPolicy.GROUP_FIND_HUB_OFFLINE ->
                R.string.gms_power_group_find_hub_offline_title to R.string.gms_power_group_find_hub_offline_desc
            GmsPowerPolicy.GROUP_NEARBY_SHARING ->
                R.string.gms_power_group_nearby_sharing_title to R.string.gms_power_group_nearby_sharing_desc
            GmsPowerPolicy.GROUP_EXTRA_SENSORS_TETHER ->
                R.string.gms_power_group_extra_sensors_tether_title to R.string.gms_power_group_extra_sensors_tether_desc
            GmsPowerPolicy.GROUP_TELEMETRY_DIAGNOSTICS ->
                R.string.gms_power_group_telemetry_diagnostics_title to R.string.gms_power_group_telemetry_diagnostics_desc
            else ->
                R.string.gms_power_group_background_scanning_title to R.string.gms_power_group_background_scanning_desc
        }
    }

    private fun showGmsPowerGroupsDialog() {
        val saved = prefs.gmsPowerEnabledGroups
        val live = gmsPowerLiveState
        val groups = GmsPowerPolicy.GROUPS
        val labels = groups.map { group ->
            val (titleRes, descRes) = gmsPowerGroupStrings(group.id)
            val isOff = live?.groupStatuses?.get(group.id)?.isFullyOptimized == true
            val tag = getString(if (isOff) R.string.gms_power_tag_off else R.string.gms_power_tag_on)
            "${getString(titleRes)} $tag\n${getString(descRes)}"
        }.toTypedArray()
        val checked = BooleanArray(groups.size) { index ->
            groups[index].id in saved
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.gms_power_dialog_title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNeutralButton(R.string.gms_power_select_all) { _, _ ->
                applyGmsPowerChanges(
                    enabled = true,
                    groups = GmsPowerPolicy.ALL_GROUP_IDS,
                    revertOnFailure = false
                )
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.gms_power_apply_btn) { _, _ ->
                val updated = LinkedHashSet<String>()
                groups.forEachIndexed { index, group ->
                    if (checked[index]) {
                        updated.add(group.id)
                    }
                }
                if (updated.isEmpty()) {
                    applyGmsPowerChanges(
                        enabled = false,
                        groups = emptySet(),
                        revertOnFailure = false
                    )
                } else {
                    applyGmsPowerChanges(
                        enabled = true,
                        groups = updated,
                        revertOnFailure = false
                    )
                }
            }
            .show()
    }
}
