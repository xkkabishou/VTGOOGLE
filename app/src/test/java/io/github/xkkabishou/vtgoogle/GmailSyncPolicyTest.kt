package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.GmailSyncPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailSyncPolicyTest {
    private fun systemSync(
        schedulerUid: Int = 1000,
        sourcePackage: String? = "com.google.android.gm",
        servicePackage: String? = "android",
        serviceClass: String? = "com.android.server.content.SyncJobService"
    ) = GmailSyncPolicy.isSystemSync(schedulerUid, sourcePackage, servicePackage, serviceClass)

    private fun pushSync(
        sourceUid: Int = 10123,
        ownerUid: Int = 10123,
        requester: Int = 10123,
        provider: String? = "gmail-ls",
        accountType: String? = "com.google",
        periodic: Boolean = false,
        reason: Int = 7,
        priority: Int = 1
    ) = GmailSyncPolicy.isPushSync(sourceUid, ownerUid, requester, provider, accountType, periodic, reason, priority)

    @Test
    fun acceptsBothPrioritiesWithoutRequiringExpeditedQuota() {
        assertTrue(systemSync())
        assertTrue(pushSync(priority = 1))
        assertTrue(pushSync(priority = 2))
    }

    @Test
    fun excludesOtherServicesAndPackages() {
        assertFalse(systemSync(schedulerUid = 10123))
        assertFalse(systemSync(sourcePackage = "com.google.android.gms"))
        assertFalse(systemSync(sourcePackage = null))
        assertFalse(systemSync(servicePackage = GmailSyncPolicy.PACKAGE))
        assertFalse(systemSync(serviceClass = "androidx.work.impl.background.systemjob.SystemJobService"))
        assertFalse(systemSync(serviceClass = null))
    }

    @Test
    fun requiresSameApplicationAndUser() {
        assertFalse(pushSync(sourceUid = -1, ownerUid = -1, requester = -1))
        assertFalse(pushSync(sourceUid = 0, ownerUid = 0, requester = 0))
        assertFalse(pushSync(ownerUid = 110123))
        assertFalse(pushSync(requester = 1000))
        assertFalse(pushSync(requester = -4))
        assertTrue(pushSync(sourceUid = 110123, ownerUid = 110123, requester = 110123))
    }

    @Test
    fun leavesOtherAccountTypesAndBackgroundWorkAlone() {
        assertFalse(pushSync(provider = "contacts"))
        assertFalse(pushSync(provider = null))
        assertFalse(pushSync(accountType = "com.android.exchange"))
        assertFalse(pushSync(accountType = null))
        assertFalse(pushSync(periodic = true))
        assertFalse(pushSync(reason = 1))
        assertFalse(pushSync(reason = -1))
    }

    @Test
    fun rejectsMissingOrUnrecognisedPriority() {
        for (value in listOf(Int.MIN_VALUE, -1, 0, 3, Int.MAX_VALUE)) {
            assertFalse(pushSync(priority = value))
        }
    }
}
