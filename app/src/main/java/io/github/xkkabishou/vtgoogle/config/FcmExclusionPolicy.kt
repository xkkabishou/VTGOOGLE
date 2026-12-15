package io.github.xkkabishou.vtgoogle.config

/** 根据系统推送接入情况和用户选择，决定哪些应用应排除在 FCM 唤醒范围之外，减少重复通知。 */
object FcmExclusionPolicy {

    const val ACTION_VIVO_PUSH_RECEIVE = "com.vivo.pushclient.action.RECEIVE"

    val NEVER_EXCLUDE_PACKAGES: Set<String> = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "android"
    )

    val DEFAULT_EXCLUDED_PACKAGES: Set<String> = linkedSetOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.wework",
        "com.tencent.qqmusic",
        "com.tencent.wetype",
        "com.xingin.xhs",
        "com.ss.android.ugc.aweme",
        "com.smile.gifmaker",
        "com.sina.weibo",
        "tv.danmaku.bili",
        "com.zhihu.android",
        "com.baidu.tieba",
        "com.coolapk.market",
        "gov.pianzong.androidnga",
        "com.eg.android.AlipayGphone",
        "com.taobao.taobao",
        "com.taobao.idlefish",
        "com.taobao.trip",
        "com.alibaba.android.rimet",
        "com.autonavi.minimap",
        "com.alicloud.databox",
        "com.baidu.netdisk",
        "com.quark.browser",
        "com.jingdong.app.mall",
        "com.xunmeng.pinduoduo",
        "com.sankuai.meituan",
        "com.dianping.v1",
        "com.sdu.didi.psnger",
        "com.unionpay",
        "com.MobileTicket",
        "com.umetrip.android.msky.app",
        "ctrip.android.view",
        "com.sf.activity",
        "com.ss.android.lark",
        "com.netease.cloudmusic",
        "com.wuba.zhuanzhuan",
        "com.smzdm.client.android",
        "com.csair.mbp",
        "cmb.pb",
        "com.xiaomi.smarthome"
    )

    val DEFAULT_EXCLUDED_PACKAGES_SERIALIZED: String = serializePackageSet(DEFAULT_EXCLUDED_PACKAGES)

    fun parsePackageSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        val result = LinkedHashSet<String>()
        raw.split('\n', '\r', ',', ';').forEach { token ->
            val pkg = token.trim()
            if (pkg.isNotEmpty() && !pkg.startsWith("#") && pkg !in NEVER_EXCLUDE_PACKAGES) {
                result.add(pkg)
            }
        }
        return result
    }

    fun serializePackageSet(packages: Collection<String>): String {
        return packages
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it !in NEVER_EXCLUDE_PACKAGES }
            .distinct()
            .sorted()
            .joinToString("\n")
    }

    fun shouldExclude(
        targetPkg: String?,
        autoExcludeVivoPush: Boolean,
        hasVivoPushReceiver: (String) -> Boolean,
        excludedPackages: Set<String>
    ): Boolean {
        if (targetPkg.isNullOrBlank()) return false
        if (targetPkg in NEVER_EXCLUDE_PACKAGES) return false
        if (targetPkg in excludedPackages) return true
        if (autoExcludeVivoPush && hasVivoPushReceiver(targetPkg)) return true
        return false
    }
}
