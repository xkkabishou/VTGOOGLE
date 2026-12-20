package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.FcmDeliveryPolicy
import io.github.xkkabishou.vtgoogle.config.VtConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FcmDeliveryPolicyTest {
    private val policy = FcmDeliveryPolicy()
    private val pkg = "com.example.receiver"
    private val uid = 10123

    @Test
    fun requiresGoogleSenderAndRealReceiverAction() {
        val action = FcmDeliveryPolicy.RECEIVE
        val google = VtConfig.GMS_PACKAGE
        assertTrue(FcmDeliveryPolicy.isDelivery(action, google, 10019, google, 10019))
        assertFalse(FcmDeliveryPolicy.isDelivery(null, google, 10019, google, 10019))
        assertFalse(FcmDeliveryPolicy.isDelivery(action, pkg, 10019, google, 10019))
        assertFalse(FcmDeliveryPolicy.isDelivery(action, google, 10019, pkg, 10019))
        assertFalse(FcmDeliveryPolicy.isDelivery(action, google, 10019, google, uid))
        assertFalse(FcmDeliveryPolicy.isDelivery(action, google, -1, google, -1))
    }

    @Test
    fun isolatesUsersPackagesAndWorkQueuedBeforeDelivery() {
        assertFalse(policy.allows(uid, pkg, 100, 101))
        policy.record(uid, pkg, 100)
        assertFalse(policy.allows(uid, pkg, 99, 101))
        assertFalse(policy.allows(uid, pkg, 102, 101))
        assertFalse(policy.allows(uid, "other", 100, 101))
        assertFalse(policy.allows(uid + 100000, pkg, 100, 101))
        assertTrue(policy.allows(uid, pkg, 100, 100))
        assertTrue(policy.allows(uid, pkg, 108, 10099))
        assertFalse(policy.allows(uid, pkg, 108, 10100))
    }

    @Test
    fun overlappingPushesDoNotReviveStaleWork() {
        policy.record(uid, pkg, 1)
        policy.record(uid, pkg, 1000)
        assertTrue(policy.allows(uid, pkg, 5, 1001))
        assertFalse(policy.allows(uid, pkg, 5, 10005))
        policy.record(uid, pkg, 20000)
        assertFalse(policy.allows(uid, pkg, 19999, 20001))
        policy.record(uid, "other", 20002)
        assertFalse(policy.allows(uid, pkg, 20002, 20002))
    }

    @Test
    fun doesNotExemptScheduledOrThirdPartyWork() {
        assertTrue(FcmDeliveryPolicy.isImmediateJob(uid, uid, pkg, pkg, false, 0))
        assertFalse(FcmDeliveryPolicy.isImmediateJob(1000, uid, pkg, pkg, false, 0))
        assertFalse(FcmDeliveryPolicy.isImmediateJob(uid, uid, pkg, "other", false, 0))
        assertFalse(FcmDeliveryPolicy.isImmediateJob(uid, uid, pkg, pkg, true, 0))
        assertFalse(FcmDeliveryPolicy.isImmediateJob(uid, uid, pkg, pkg, false, 1))
    }

    @Test
    fun preservesExplicitStopsAndSecureCleanup() {
        assertTrue(FcmDeliveryPolicy.isMemoryReclaim(0, "low memory", false))
        for (reason in listOf("cleaner", "single-cleaner", "user request", null)) {
            assertFalse(FcmDeliveryPolicy.isMemoryReclaim(0, reason, false))
        }
        assertFalse(FcmDeliveryPolicy.isMemoryReclaim(999, "low memory", false))
        assertFalse(FcmDeliveryPolicy.isMemoryReclaim(0, "low memory", true))
    }
}
