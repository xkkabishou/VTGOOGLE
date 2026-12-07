package io.github.vtgoogle.dex

import java.io.File
import java.lang.reflect.Modifier
import java.util.zip.ZipFile

/**
 * Dynamically resolves obfuscated class and method names inside `com.vivo.upslide` APKs
 * using stable log strings and bytecode invocation patterns, avoiding brittle hardcoded names.
 */
object UpSlideSignatureResolver {

    private const val ANCHOR_LONG_CLICK = "CopilotStep1-LongClick-mLongClickTriggerCopilotRunnable"
    private const val ANCHOR_SET_IN_COPILOT = "setInCopilotProcess false, caller:"
    private const val ANCHOR_CAN_TRIGGER_SWITCH = "canTriggerCopilot: isTriggerCopilotSwitchOn="
    private const val ANCHOR_CANCEL_RECENT = "cancelRecentAnimation:"
    private const val ANCHOR_SIDE_SLIP_STATUS = "onSideSlipStatusChanged:"
    private const val ANCHOR_CIRCLE_SEARCH = "isCircleSearchEnabled, csPkgName = "
    private const val ANCHOR_CIRCLE_SEARCH_FALLBACK = "isCtsEnabled = "

    private val ALL_ANCHORS = listOf(
        ANCHOR_LONG_CLICK,
        ANCHOR_SET_IN_COPILOT,
        ANCHOR_CAN_TRIGGER_SWITCH,
        ANCHOR_CANCEL_RECENT,
        ANCHOR_SIDE_SLIP_STATUS,
        ANCHOR_CIRCLE_SEARCH,
        ANCHOR_CIRCLE_SEARCH_FALLBACK
    )

    fun resolveWithCache(apkPath: String, cacheFile: File?): UpSlideSignatures {
        val apkFile = File(apkPath)
        val fingerprint = buildFingerprint(apkFile)

        if (cacheFile != null && cacheFile.isFile) {
            runCatching {
                val cached = UpSlideSignatures.fromPropertiesString(cacheFile.readText(), markFromCache = true)
                if (cached.apkFingerprint == fingerprint && cached.isCoreReady) {
                    return cached
                }
            }
        }

        val resolved = resolve(apkPath, fingerprint)
        if (cacheFile != null && resolved.isCoreReady) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(resolved.toPropertiesString())
            }
        }
        return resolved
    }

    fun resolve(apkPath: String, fingerprint: String = buildFingerprint(File(apkPath))): UpSlideSignatures {
        val startNs = System.nanoTime()

        var longClickRunnableDesc: String? = null
        var fallbackRunnableDesc: String? = null
        var copilotProcessDesc: String? = null
        var setInCopilotMethod: String? = null
        var sideSlideProcessDesc: String? = null
        var sideSlideTrueMethod: String? = null
        var sideSlideFalseMethod: String? = null
        var launcherHelperDesc: String? = null
        var launcherGetInstanceMethod: String? = null
        var cancelRecentAnimationMethod: String? = null
        var onSideSlipStatusChangedMethod: String? = null
        var statusManagerDesc: String? = null
        var isTriggerCopilotSwitchOnMethod: String? = null
        var circleSearchUtilsDesc: String? = null
        var isCircleSearchEnabledMethod: String? = null

        ZipFile(apkPath).use { zip ->
            val dexEntries = zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("classes") && it.name.endsWith(".dex") }
                .sortedBy { it.name }
                .toList()

            for (entry in dexEntries) {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val parser = DexParser(bytes)
                if (!parser.containsAnyString(ALL_ANCHORS)) {
                    continue
                }

                val classDefs = parser.readClassDefs()
                val classDataCache = HashMap<Int, DexParser.ClassData>(classDefs.size / 4 + 16)
                fun getClassData(def: DexParser.ClassDef): DexParser.ClassData {
                    return classDataCache.getOrPut(def.classIdx) {
                        parser.readClassData(def.classDataOffset)
                    }
                }

                // Pass 1: String-anchored direct discovery
                for (def in classDefs) {
                    if (def.classDataOffset == 0) continue
                    val data = getClassData(def)
                    val interfaces = parser.readInterfaces(def.interfacesOffset)
                    val implementsRunnable = "Ljava/lang/Runnable;" in interfaces

                    for (method in data.allMethods()) {
                        if (method.codeOffset == 0) continue
                        val events = parser.decodeMethodEvents(method.codeOffset)
                        if (events.isEmpty()) continue

                        val strings = events.asSequence()
                            .filterIsInstance<DexParser.BytecodeEvent.StringConst>()
                            .map { it.value }
                            .toList()
                        if (strings.isEmpty()) continue

                        if (longClickRunnableDesc == null &&
                            implementsRunnable &&
                            method.name == "run" &&
                            method.protoDescriptor == "()V" &&
                            strings.any { it.contains(ANCHOR_LONG_CLICK) }
                        ) {
                            longClickRunnableDesc = def.descriptor
                        }

                        if (copilotProcessDesc == null &&
                            method.protoDescriptor == "(ZLjava/lang/String;)V" &&
                            strings.any { it.contains(ANCHOR_SET_IN_COPILOT) }
                        ) {
                            copilotProcessDesc = def.descriptor
                            setInCopilotMethod = method.name
                        }

                        if (launcherHelperDesc == null &&
                            method.protoDescriptor == "()V" &&
                            strings.any { it.contains(ANCHOR_CANCEL_RECENT) }
                        ) {
                            launcherHelperDesc = def.descriptor
                            cancelRecentAnimationMethod = method.name
                        }

                        if (onSideSlipStatusChangedMethod == null &&
                            method.protoDescriptor == "(Z)V" &&
                            strings.any { it.contains(ANCHOR_SIDE_SLIP_STATUS) }
                        ) {
                            if (launcherHelperDesc == null) {
                                launcherHelperDesc = def.descriptor
                            }
                            if (def.descriptor == launcherHelperDesc) {
                                onSideSlipStatusChangedMethod = method.name
                            }
                        }

                        if (circleSearchUtilsDesc == null &&
                            Modifier.isStatic(method.accessFlags) &&
                            method.protoDescriptor == "(Landroid/content/Context;)Z" &&
                            strings.any {
                                it.contains(ANCHOR_CIRCLE_SEARCH) || it.contains(ANCHOR_CIRCLE_SEARCH_FALLBACK)
                            }
                        ) {
                            circleSearchUtilsDesc = def.descriptor
                            isCircleSearchEnabledMethod = method.name
                        }

                        if (statusManagerDesc == null &&
                            strings.any { it.contains(ANCHOR_CAN_TRIGGER_SWITCH) }
                        ) {
                            if (copilotProcessDesc == null) {
                                copilotProcessDesc = def.descriptor
                            }
                            val anchorIdx = events.indexOfFirst {
                                it is DexParser.BytecodeEvent.StringConst &&
                                    it.value.contains(ANCHOR_CAN_TRIGGER_SWITCH)
                            }
                            if (anchorIdx >= 0) {
                                for (i in (anchorIdx + 1) until events.size) {
                                    val ev = events[i]
                                    if (ev is DexParser.BytecodeEvent.MethodInvoke &&
                                        (ev.opcode == 0x6E || ev.opcode == 0x74) &&
                                        ev.protoDescriptor == "()Z" &&
                                        !ev.ownerDescriptor.startsWith("Ljava/") &&
                                        !ev.ownerDescriptor.startsWith("Landroid/") &&
                                        ev.ownerDescriptor != def.descriptor
                                    ) {
                                        statusManagerDesc = ev.ownerDescriptor
                                        isTriggerCopilotSwitchOnMethod = ev.name
                                        break
                                    }
                                }
                            }
                        }
                    }
                }

                // Pass 2: Structural discovery in the same DEX
                if (launcherHelperDesc != null && launcherGetInstanceMethod == null) {
                    val helperDef = classDefs.firstOrNull { it.descriptor == launcherHelperDesc }
                    if (helperDef != null) {
                        val expectedProto = "(Landroid/content/Context;)$launcherHelperDesc"
                        launcherGetInstanceMethod = getClassData(helperDef).allMethods()
                            .firstOrNull {
                                Modifier.isStatic(it.accessFlags) && it.protoDescriptor == expectedProto
                            }?.name
                    }
                }

                if (copilotProcessDesc != null && fallbackRunnableDesc == null) {
                    for (def in classDefs) {
                        if (def.classDataOffset == 0 || def.descriptor == longClickRunnableDesc) continue
                        val interfaces = parser.readInterfaces(def.interfacesOffset)
                        if ("Ljava/lang/Runnable;" !in interfaces) continue

                        val data = getClassData(def)
                        val holdsCopilotField = data.instanceFields.any { it.typeDescriptor == copilotProcessDesc }
                        if (!holdsCopilotField) continue

                        val runMethod = data.allMethods().firstOrNull {
                            it.name == "run" && it.protoDescriptor == "()V" && it.codeOffset != 0
                        } ?: continue

                        val events = parser.decodeMethodEvents(runMethod.codeOffset)
                        val invokesToast = events.any {
                            it is DexParser.BytecodeEvent.MethodInvoke &&
                                it.ownerDescriptor == "Landroid/widget/Toast;" &&
                                it.name == "makeText"
                        }

                        val boolSetters = events.asSequence()
                            .filterIsInstance<DexParser.BytecodeEvent.MethodInvoke>()
                            .filter {
                                (it.opcode == 0x6E || it.opcode == 0x74) &&
                                    it.protoDescriptor == "(Z)V" &&
                                    !it.ownerDescriptor.startsWith("Landroid/") &&
                                    !it.ownerDescriptor.startsWith("Ljava/") &&
                                    it.ownerDescriptor != copilotProcessDesc &&
                                    it.ownerDescriptor != launcherHelperDesc
                            }
                            .distinctBy { it.ownerDescriptor to it.name }
                            .toList()

                        if (invokesToast || boolSetters.size >= 2) {
                            fallbackRunnableDesc = def.descriptor
                            if (boolSetters.size >= 2) {
                                val targetOwner = boolSetters[0].ownerDescriptor
                                val pair = boolSetters.filter { it.ownerDescriptor == targetOwner }
                                if (pair.size >= 2) {
                                    sideSlideProcessDesc = targetOwner
                                    sideSlideTrueMethod = pair[0].name
                                    sideSlideFalseMethod = pair[1].name
                                }
                            }
                            break
                        }
                    }
                }
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return UpSlideSignatures(
            apkFingerprint = fingerprint,
            longClickRunnableClass = longClickRunnableDesc?.let(DexParser::descriptorToClassName),
            fallbackRunnableClass = fallbackRunnableDesc?.let(DexParser::descriptorToClassName),
            copilotEventProcessClass = copilotProcessDesc?.let(DexParser::descriptorToClassName),
            setInCopilotProcessMethod = setInCopilotMethod,
            sideSlideProcessClass = sideSlideProcessDesc?.let(DexParser::descriptorToClassName),
            sideSlideTrueMethod = sideSlideTrueMethod,
            sideSlideFalseMethod = sideSlideFalseMethod,
            launcherHelperClass = launcherHelperDesc?.let(DexParser::descriptorToClassName),
            launcherGetInstanceMethod = launcherGetInstanceMethod,
            cancelRecentAnimationMethod = cancelRecentAnimationMethod,
            onSideSlipStatusChangedMethod = onSideSlipStatusChangedMethod,
            statusManagerClass = statusManagerDesc?.let(DexParser::descriptorToClassName),
            isTriggerCopilotSwitchOnMethod = isTriggerCopilotSwitchOnMethod,
            circleSearchUtilsClass = circleSearchUtilsDesc?.let(DexParser::descriptorToClassName),
            isCircleSearchEnabledMethod = isCircleSearchEnabledMethod,
            resolveTimeMs = elapsedMs,
            fromCache = false
        )
    }

    private fun buildFingerprint(file: File): String {
        return "${file.absolutePath}|${file.length()}|${file.lastModified()}|v1"
    }
}
