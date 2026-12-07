package io.github.vtgoogle.xposed

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks runtime installation status for individual hooks inside `system_server`.
 */
object HookRegistry {
    private val states = ConcurrentHashMap<String, Boolean>()

    fun mark(hookId: String, success: Boolean) {
        states[hookId] = success
    }

    fun isHooked(hookId: String): Boolean {
        return states[hookId] == true
    }
}
