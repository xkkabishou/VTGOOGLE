package io.github.vtgoogle.dex

import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/**
 * Resolved obfuscated class and method names for `com.vivo.upslide`.
 */
data class UpSlideSignatures(
    val apkFingerprint: String = "",
    val longClickRunnableClass: String? = null,
    val fallbackRunnableClass: String? = null,
    val copilotEventProcessClass: String? = null,
    val setInCopilotProcessMethod: String? = null,
    val sideSlideProcessClass: String? = null,
    val sideSlideTrueMethod: String? = null,
    val sideSlideFalseMethod: String? = null,
    val launcherHelperClass: String? = null,
    val launcherGetInstanceMethod: String? = null,
    val cancelRecentAnimationMethod: String? = null,
    val onSideSlipStatusChangedMethod: String? = null,
    val statusManagerClass: String? = null,
    val isTriggerCopilotSwitchOnMethod: String? = null,
    val circleSearchUtilsClass: String? = null,
    val isCircleSearchEnabledMethod: String? = null,
    val resolveTimeMs: Long = 0L,
    val fromCache: Boolean = false
) {
    val totalCount: Int get() = 15

    val matchedCount: Int
        get() = listOf(
            longClickRunnableClass,
            fallbackRunnableClass,
            copilotEventProcessClass,
            setInCopilotProcessMethod,
            sideSlideProcessClass,
            sideSlideTrueMethod,
            sideSlideFalseMethod,
            launcherHelperClass,
            launcherGetInstanceMethod,
            cancelRecentAnimationMethod,
            onSideSlipStatusChangedMethod,
            statusManagerClass,
            isTriggerCopilotSwitchOnMethod,
            circleSearchUtilsClass,
            isCircleSearchEnabledMethod
        ).count { !it.isNullOrEmpty() }

    val isCoreReady: Boolean
        get() = !longClickRunnableClass.isNullOrEmpty() && !copilotEventProcessClass.isNullOrEmpty()

    val isFullyResolved: Boolean
        get() = matchedCount == totalCount

    fun toPropertiesString(): String {
        val props = Properties()
        props.setProperty("apkFingerprint", apkFingerprint)
        longClickRunnableClass?.let { props.setProperty("longClickRunnableClass", it) }
        fallbackRunnableClass?.let { props.setProperty("fallbackRunnableClass", it) }
        copilotEventProcessClass?.let { props.setProperty("copilotEventProcessClass", it) }
        setInCopilotProcessMethod?.let { props.setProperty("setInCopilotProcessMethod", it) }
        sideSlideProcessClass?.let { props.setProperty("sideSlideProcessClass", it) }
        sideSlideTrueMethod?.let { props.setProperty("sideSlideTrueMethod", it) }
        sideSlideFalseMethod?.let { props.setProperty("sideSlideFalseMethod", it) }
        launcherHelperClass?.let { props.setProperty("launcherHelperClass", it) }
        launcherGetInstanceMethod?.let { props.setProperty("launcherGetInstanceMethod", it) }
        cancelRecentAnimationMethod?.let { props.setProperty("cancelRecentAnimationMethod", it) }
        onSideSlipStatusChangedMethod?.let { props.setProperty("onSideSlipStatusChangedMethod", it) }
        statusManagerClass?.let { props.setProperty("statusManagerClass", it) }
        isTriggerCopilotSwitchOnMethod?.let { props.setProperty("isTriggerCopilotSwitchOnMethod", it) }
        circleSearchUtilsClass?.let { props.setProperty("circleSearchUtilsClass", it) }
        isCircleSearchEnabledMethod?.let { props.setProperty("isCircleSearchEnabledMethod", it) }
        props.setProperty("resolveTimeMs", resolveTimeMs.toString())

        val writer = StringWriter()
        props.store(writer, "VTGOOGLE UpSlide signature cache")
        return writer.toString()
    }

    companion object {
        fun fromPropertiesString(content: String, markFromCache: Boolean = true): UpSlideSignatures {
            val props = Properties()
            props.load(StringReader(content))
            fun getOpt(key: String): String? = props.getProperty(key)?.takeIf { it.isNotEmpty() }
            return UpSlideSignatures(
                apkFingerprint = props.getProperty("apkFingerprint", ""),
                longClickRunnableClass = getOpt("longClickRunnableClass"),
                fallbackRunnableClass = getOpt("fallbackRunnableClass"),
                copilotEventProcessClass = getOpt("copilotEventProcessClass"),
                setInCopilotProcessMethod = getOpt("setInCopilotProcessMethod"),
                sideSlideProcessClass = getOpt("sideSlideProcessClass"),
                sideSlideTrueMethod = getOpt("sideSlideTrueMethod"),
                sideSlideFalseMethod = getOpt("sideSlideFalseMethod"),
                launcherHelperClass = getOpt("launcherHelperClass"),
                launcherGetInstanceMethod = getOpt("launcherGetInstanceMethod"),
                cancelRecentAnimationMethod = getOpt("cancelRecentAnimationMethod"),
                onSideSlipStatusChangedMethod = getOpt("onSideSlipStatusChangedMethod"),
                statusManagerClass = getOpt("statusManagerClass"),
                isTriggerCopilotSwitchOnMethod = getOpt("isTriggerCopilotSwitchOnMethod"),
                circleSearchUtilsClass = getOpt("circleSearchUtilsClass"),
                isCircleSearchEnabledMethod = getOpt("isCircleSearchEnabledMethod"),
                resolveTimeMs = props.getProperty("resolveTimeMs", "0").toLongOrNull() ?: 0L,
                fromCache = markFromCache
            )
        }
    }
}
