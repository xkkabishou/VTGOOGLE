package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.FcmExclusionPolicy
import io.github.xkkabishou.vtgoogle.xposed.hooks.FcmPushHook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FcmExclusionPolicyTest {

    @Test
    fun parsePackageSet_handlesSeparatorsCommentsBlanksAndProtectedPackages() {
        val raw = """
            # comment line
            com.tencent.mm, com.xingin.xhs;
            com.google.android.gms
            com.android.vending

            android
              com.taobao.idlefish
        """.trimIndent()

        val parsed = FcmExclusionPolicy.parsePackageSet(raw)
        assertEquals(
            setOf("com.tencent.mm", "com.xingin.xhs", "com.taobao.idlefish"),
            parsed
        )
    }

    @Test
    fun serializePackageSet_deduplicatesSortsAndStripsProtectedPackages() {
        val serialized = FcmExclusionPolicy.serializePackageSet(
            listOf(
                "com.xingin.xhs",
                "com.google.android.gms",
                "com.tencent.mm",
                "com.xingin.xhs",
                "  ",
                "#ignored",
                "android"
            )
        )
        assertEquals("com.tencent.mm\ncom.xingin.xhs", serialized)
    }

    @Test
    fun shouldExclude_respectsDefaultsOverseasVivoPushAndNeverExclude() {
        val defaults = FcmExclusionPolicy.DEFAULT_EXCLUDED_PACKAGES

        assertTrue(FcmExclusionPolicy.shouldExclude("com.tencent.mm", true, { false }, defaults))
        assertTrue(FcmExclusionPolicy.shouldExclude("com.tencent.mobileqq", true, { false }, defaults))
        assertTrue(FcmExclusionPolicy.shouldExclude("com.xingin.xhs", true, { false }, defaults))
        assertTrue(FcmExclusionPolicy.shouldExclude("com.taobao.idlefish", true, { false }, defaults))
        assertTrue(FcmExclusionPolicy.shouldExclude("com.unionpay", true, { false }, defaults))

        assertFalse(FcmExclusionPolicy.shouldExclude("com.grabtaxi.passenger", true, { false }, defaults))
        assertFalse(FcmExclusionPolicy.shouldExclude("com.google.android.gm", true, { false }, defaults))
        assertFalse(FcmExclusionPolicy.shouldExclude("com.whatsapp", true, { false }, defaults))

        assertTrue(FcmExclusionPolicy.shouldExclude("com.example.cnapp", true, { true }, defaults))
        assertFalse(FcmExclusionPolicy.shouldExclude("com.example.cnapp", false, { true }, defaults))

        val poisoned = defaults + FcmExclusionPolicy.NEVER_EXCLUDE_PACKAGES
        assertFalse(FcmExclusionPolicy.shouldExclude("com.google.android.gms", true, { true }, poisoned))
        assertFalse(FcmExclusionPolicy.shouldExclude("com.android.vending", true, { true }, poisoned))
        assertFalse(FcmExclusionPolicy.shouldExclude("android", true, { true }, poisoned))

        assertFalse(FcmExclusionPolicy.shouldExclude(null, true, { true }, defaults))
        assertFalse(FcmExclusionPolicy.shouldExclude("   ", true, { true }, defaults))
    }

    @Test
    fun shouldForceUnfreezeService_matchesGmsOrFcmBringupOnly() {
        assertTrue(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = "bring up service",
                recentCallerPkg = "com.google.android.gms",
                intentAction = null
            )
        )
        assertTrue(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = "BRING UP SERVICE",
                recentCallerPkg = "com.google.android.gms",
                intentAction = null
            )
        )
        assertTrue(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = "bring up service",
                recentCallerPkg = "com.google.android.gm",
                intentAction = "com.google.firebase.MESSAGING_EVENT"
            )
        )
        assertFalse(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = true,
                reason = "bring up service",
                recentCallerPkg = "com.google.android.gms",
                intentAction = "com.google.firebase.MESSAGING_EVENT"
            )
        )
        assertFalse(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = "unbind service",
                recentCallerPkg = "com.google.android.gms",
                intentAction = "com.google.firebase.MESSAGING_EVENT"
            )
        )
        assertFalse(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = null,
                recentCallerPkg = "com.google.android.gms",
                intentAction = null
            )
        )
        assertFalse(
            FcmPushHook.shouldForceUnfreezeService(
                alreadyForceUnfreeze = false,
                reason = "bring up service",
                recentCallerPkg = "com.tencent.mm",
                intentAction = "android.intent.action.VIEW"
            )
        )
    }

    @Test
    fun shouldOverrideBroadcastStartBlock_onlyOverridesGmsWhenPrevented() {
        assertTrue(FcmPushHook.shouldOverrideBroadcastStartBlock(true, "com.google.android.gms"))
        assertFalse(FcmPushHook.shouldOverrideBroadcastStartBlock(false, "com.google.android.gms"))
        assertFalse(FcmPushHook.shouldOverrideBroadcastStartBlock(true, null))
        assertFalse(FcmPushHook.shouldOverrideBroadcastStartBlock(true, "com.tencent.mm"))
    }
}
