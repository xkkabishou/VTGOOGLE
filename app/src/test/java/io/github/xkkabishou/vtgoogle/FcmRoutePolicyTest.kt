package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.FcmRoutePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FcmRoutePolicyTest {
    @Test fun onlyPrimaryGmsProcess() {
        assertTrue(FcmRoutePolicy.isTargetProcess("com.google.android.gms", 10123))
        assertFalse(FcmRoutePolicy.isTargetProcess("com.google.android.gms", 110123))
        assertFalse(FcmRoutePolicy.isTargetProcess("com.google.android.gms", 1000))
        assertFalse(FcmRoutePolicy.isTargetProcess("com.google.android.gms.ui", 10123))
        assertFalse(FcmRoutePolicy.isTargetProcess("com.google.android.gm", 10123))
    }

    @Test fun requiresEnabledBypassableVpn() {
        assertTrue(FcmRoutePolicy.shouldRoute(true, true, true))
        assertFalse(FcmRoutePolicy.shouldRoute(false, true, true))
        assertFalse(FcmRoutePolicy.shouldRoute(true, false, true))
        assertFalse(FcmRoutePolicy.shouldRoute(true, true, false))
    }

    @Test fun onlyMatchingOneShotGoogleWakeups() {
        for (action in listOf("GCM_CONN_ALARM", "GCM_HB_ALARM")) {
            fun matches(pkg: String = "com.google.android.gms", tag: String? = action,
                        uid: Int = 10123, type: Int = 2, interval: Long = 0) =
                FcmRoutePolicy.shouldExemptAlarm(pkg, action, tag, uid, type, interval)
            assertTrue(matches())
            assertFalse(matches(tag = null))
            assertFalse(matches(tag = action + "_EXTRA"))
            assertFalse(matches(pkg = "com.google.android.gm"))
            assertFalse(matches(uid = 110123))
            assertFalse(matches(uid = 1000))
            assertFalse(matches(type = 3))
            assertFalse(matches(interval = 60000))
        }
    }

    @Test fun rejectsOtherOrMismatchedTags() {
        for (tag in listOf(null, "", "GCM_HB_ALARM_EXTRA", "GCM_CONN_ALARM ", "GCM_OTHER")) {
            assertFalse(FcmRoutePolicy.shouldExemptAlarm("com.google.android.gms", tag, tag, 10123, 2, 0))
        }
        assertFalse(FcmRoutePolicy.shouldExemptAlarm(
            "com.google.android.gms", "GCM_CONN_ALARM", "GCM_HB_ALARM", 10123, 2, 0
        ))
    }
}
