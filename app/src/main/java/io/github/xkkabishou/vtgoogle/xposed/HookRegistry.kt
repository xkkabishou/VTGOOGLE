package io.github.xkkabishou.vtgoogle.xposed

import java.util.concurrent.ConcurrentHashMap

/** 记录系统服务中每项钩子的实际安装状态，供设置页核对。 */
object HookRegistry {
    private val states = ConcurrentHashMap<String, Boolean>()

    fun mark(hookId: String, success: Boolean) {
        states[hookId] = success
    }

    fun isHooked(hookId: String): Boolean {
        return states[hookId] == true
    }
}
