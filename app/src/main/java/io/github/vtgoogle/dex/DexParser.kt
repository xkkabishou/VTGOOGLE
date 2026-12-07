package io.github.vtgoogle.dex

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight, pure-JVM Dalvik Executable (DEX) parser.
 * Parses string/type/proto/field/method tables, class definitions, and decodes
 * method bytecode into ordered [BytecodeEvent] entries (string constants & method invocations)
 * without requiring any native libraries.
 */
class DexParser(rawBytes: ByteArray) {

    data class FieldEntry(
        val fieldIdx: Int,
        val name: String,
        val typeDescriptor: String
    )

    data class MethodEntry(
        val methodIdx: Int,
        val name: String,
        val protoDescriptor: String,
        val accessFlags: Int,
        val codeOffset: Int
    )

    data class ClassData(
        val staticFields: List<FieldEntry>,
        val instanceFields: List<FieldEntry>,
        val directMethods: List<MethodEntry>,
        val virtualMethods: List<MethodEntry>
    ) {
        fun allMethods(): Sequence<MethodEntry> = directMethods.asSequence() + virtualMethods.asSequence()
        fun allFields(): Sequence<FieldEntry> = staticFields.asSequence() + instanceFields.asSequence()
    }

    data class ClassDef(
        val classIdx: Int,
        val descriptor: String,
        val accessFlags: Int,
        val superclassDescriptor: String?,
        val interfacesOffset: Int,
        val classDataOffset: Int
    )

    sealed class BytecodeEvent {
        data class StringConst(val value: String) : BytecodeEvent()
        data class MethodInvoke(
            val opcode: Int,
            val ownerDescriptor: String,
            val name: String,
            val protoDescriptor: String
        ) : BytecodeEvent()
    }

    private val data: ByteArray = rawBytes
    private val buf: ByteBuffer = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)

    val stringCount: Int
    private val stringIdsOffset: Int
    val typeCount: Int
    private val typeIdsOffset: Int
    val protoCount: Int
    private val protoIdsOffset: Int
    val fieldCount: Int
    private val fieldIdsOffset: Int
    val methodCount: Int
    private val methodIdsOffset: Int
    val classCount: Int
    private val classDefsOffset: Int

    private val stringCache: Array<String?>
    private val protoCache: Array<String?>

    init {
        require(data.size >= 0x70) { "DEX file too small: ${data.size}" }
        require(
            data[0] == 'd'.code.toByte() &&
                data[1] == 'e'.code.toByte() &&
                data[2] == 'x'.code.toByte() &&
                data[3] == '\n'.code.toByte() &&
                data[7] == 0.toByte()
        ) { "Invalid DEX magic header" }

        stringCount = buf.getInt(0x38)
        stringIdsOffset = buf.getInt(0x3C)
        typeCount = buf.getInt(0x40)
        typeIdsOffset = buf.getInt(0x44)
        protoCount = buf.getInt(0x48)
        protoIdsOffset = buf.getInt(0x4C)
        fieldCount = buf.getInt(0x50)
        fieldIdsOffset = buf.getInt(0x54)
        methodCount = buf.getInt(0x58)
        methodIdsOffset = buf.getInt(0x5C)
        classCount = buf.getInt(0x60)
        classDefsOffset = buf.getInt(0x64)

        stringCache = arrayOfNulls(stringCount)
        protoCache = arrayOfNulls(protoCount)
    }

    fun getString(idx: Int): String {
        if (idx < 0 || idx >= stringCount) return ""
        stringCache[idx]?.let { return it }

        val stringDataOff = buf.getInt(stringIdsOffset + idx * 4)
        var pos = stringDataOff
        val (_, nextPos) = readUleb128(data, pos)
        pos = nextPos
        val decoded = decodeMutf8(data, pos)
        stringCache[idx] = decoded
        return decoded
    }

    fun getTypeDescriptor(typeIdx: Int): String {
        if (typeIdx < 0 || typeIdx >= typeCount) return ""
        val strIdx = buf.getInt(typeIdsOffset + typeIdx * 4)
        return getString(strIdx)
    }

    fun getProtoDescriptor(protoIdx: Int): String {
        if (protoIdx < 0 || protoIdx >= protoCount) return ""
        protoCache[protoIdx]?.let { return it }

        val off = protoIdsOffset + protoIdx * 12
        val returnTypeIdx = buf.getInt(off + 4)
        val parametersOff = buf.getInt(off + 8)

        val sb = StringBuilder("(")
        if (parametersOff != 0) {
            val size = buf.getInt(parametersOff)
            for (i in 0 until size) {
                val paramTypeIdx = buf.getShort(parametersOff + 4 + i * 2).toInt() and 0xFFFF
                sb.append(getTypeDescriptor(paramTypeIdx))
            }
        }
        sb.append(')').append(getTypeDescriptor(returnTypeIdx))
        val result = sb.toString()
        protoCache[protoIdx] = result
        return result
    }

    fun getFieldDescriptor(fieldIdx: Int): Pair<String, String> {
        val off = fieldIdsOffset + fieldIdx * 8
        val typeIdx = buf.getShort(off + 2).toInt() and 0xFFFF
        val nameIdx = buf.getInt(off + 4)
        return getString(nameIdx) to getTypeDescriptor(typeIdx)
    }

    fun getMethodOwnerNameProto(methodIdx: Int): Triple<String, String, String> {
        val off = methodIdsOffset + methodIdx * 8
        val classIdx = buf.getShort(off).toInt() and 0xFFFF
        val protoIdx = buf.getShort(off + 2).toInt() and 0xFFFF
        val nameIdx = buf.getInt(off + 4)
        return Triple(getTypeDescriptor(classIdx), getString(nameIdx), getProtoDescriptor(protoIdx))
    }

    /**
     * Scans the string pool and returns true if any string contains one of [needles].
     */
    fun containsAnyString(needles: Collection<String>): Boolean {
        for (i in 0 until stringCount) {
            val s = getString(i)
            for (needle in needles) {
                if (s.contains(needle)) return true
            }
        }
        return false
    }

    fun readClassDefs(): List<ClassDef> {
        val list = ArrayList<ClassDef>(classCount)
        for (i in 0 until classCount) {
            val off = classDefsOffset + i * 32
            val classIdx = buf.getInt(off)
            val accessFlags = buf.getInt(off + 4)
            val superclassIdx = buf.getInt(off + 8)
            val interfacesOff = buf.getInt(off + 12)
            val classDataOff = buf.getInt(off + 24)
            val superDesc = if (superclassIdx == NO_INDEX) null else getTypeDescriptor(superclassIdx)
            list.add(
                ClassDef(
                    classIdx = classIdx,
                    descriptor = getTypeDescriptor(classIdx),
                    accessFlags = accessFlags,
                    superclassDescriptor = superDesc,
                    interfacesOffset = interfacesOff,
                    classDataOffset = classDataOff
                )
            )
        }
        return list
    }

    fun readInterfaces(interfacesOffset: Int): List<String> {
        if (interfacesOffset == 0) return emptyList()
        val size = buf.getInt(interfacesOffset)
        if (size <= 0) return emptyList()
        val result = ArrayList<String>(size)
        for (i in 0 until size) {
            val typeIdx = buf.getShort(interfacesOffset + 4 + i * 2).toInt() and 0xFFFF
            result.add(getTypeDescriptor(typeIdx))
        }
        return result
    }

    fun readClassData(classDataOffset: Int): ClassData {
        if (classDataOffset == 0) {
            return ClassData(emptyList(), emptyList(), emptyList(), emptyList())
        }
        var pos = classDataOffset
        val (staticFieldsSize, p1) = readUleb128(data, pos)
        val (instanceFieldsSize, p2) = readUleb128(data, p1)
        val (directMethodsSize, p3) = readUleb128(data, p2)
        val (virtualMethodsSize, p4) = readUleb128(data, p3)
        pos = p4

        val staticFields = ArrayList<FieldEntry>(staticFieldsSize)
        var fieldIdx = 0
        for (i in 0 until staticFieldsSize) {
            val (diff, np1) = readUleb128(data, pos)
            val (flags, np2) = readUleb128(data, np1)
            pos = np2
            fieldIdx += diff
            val (name, typeDesc) = getFieldDescriptor(fieldIdx)
            staticFields.add(FieldEntry(fieldIdx, name, typeDesc))
        }

        val instanceFields = ArrayList<FieldEntry>(instanceFieldsSize)
        fieldIdx = 0
        for (i in 0 until instanceFieldsSize) {
            val (diff, np1) = readUleb128(data, pos)
            val (_, np2) = readUleb128(data, np1)
            pos = np2
            fieldIdx += diff
            val (name, typeDesc) = getFieldDescriptor(fieldIdx)
            instanceFields.add(FieldEntry(fieldIdx, name, typeDesc))
        }

        val directMethods = ArrayList<MethodEntry>(directMethodsSize)
        var methodIdx = 0
        for (i in 0 until directMethodsSize) {
            val (diff, np1) = readUleb128(data, pos)
            val (flags, np2) = readUleb128(data, np1)
            val (codeOff, np3) = readUleb128(data, np2)
            pos = np3
            methodIdx += diff
            val (_, name, proto) = getMethodOwnerNameProto(methodIdx)
            directMethods.add(MethodEntry(methodIdx, name, proto, flags, codeOff))
        }

        val virtualMethods = ArrayList<MethodEntry>(virtualMethodsSize)
        methodIdx = 0
        for (i in 0 until virtualMethodsSize) {
            val (diff, np1) = readUleb128(data, pos)
            val (flags, np2) = readUleb128(data, np1)
            val (codeOff, np3) = readUleb128(data, np2)
            pos = np3
            methodIdx += diff
            val (_, name, proto) = getMethodOwnerNameProto(methodIdx)
            virtualMethods.add(MethodEntry(methodIdx, name, proto, flags, codeOff))
        }

        return ClassData(staticFields, instanceFields, directMethods, virtualMethods)
    }

    /**
     * Decodes a method's Dalvik bytecode into an ordered list of [BytecodeEvent]s.
     */
    fun decodeMethodEvents(codeOffset: Int): List<BytecodeEvent> {
        if (codeOffset == 0) return emptyList()
        val insnsSize = buf.getInt(codeOffset + 12)
        if (insnsSize <= 0) return emptyList()

        val insnsStart = codeOffset + 16
        val events = ArrayList<BytecodeEvent>()
        var pc = 0
        while (pc < insnsSize) {
            val unit0 = buf.getShort(insnsStart + pc * 2).toInt() and 0xFFFF
            val opcode = unit0 and 0xFF

            // Check pseudo-instruction payloads when opcode == 0x00
            if (opcode == 0x00 && unit0 != 0x0000) {
                when (unit0) {
                    0x0100 -> {
                        val size = buf.getShort(insnsStart + (pc + 1) * 2).toInt() and 0xFFFF
                        pc += 4 + size * 2
                        continue
                    }
                    0x0200 -> {
                        val size = buf.getShort(insnsStart + (pc + 1) * 2).toInt() and 0xFFFF
                        pc += 2 + size * 4
                        continue
                    }
                    0x0300 -> {
                        val elemWidth = buf.getShort(insnsStart + (pc + 1) * 2).toInt() and 0xFFFF
                        val size = buf.getInt(insnsStart + (pc + 2) * 2)
                        val dataUnits = (size * elemWidth + 1) / 2
                        pc += 4 + dataUnits
                        continue
                    }
                }
            }

            when (opcode) {
                0x1A -> { // const-string (21c)
                    val strIdx = buf.getShort(insnsStart + (pc + 1) * 2).toInt() and 0xFFFF
                    events.add(BytecodeEvent.StringConst(getString(strIdx)))
                }
                0x1B -> { // const-string/jumbo (31c)
                    val strIdx = buf.getInt(insnsStart + (pc + 1) * 2)
                    events.add(BytecodeEvent.StringConst(getString(strIdx)))
                }
                in 0x6E..0x72, in 0x74..0x78 -> { // invoke-*/[range] (35c / 3rc)
                    val methodIdx = buf.getShort(insnsStart + (pc + 1) * 2).toInt() and 0xFFFF
                    val (owner, name, proto) = getMethodOwnerNameProto(methodIdx)
                    events.add(BytecodeEvent.MethodInvoke(opcode, owner, name, proto))
                }
            }

            val step = OPCODE_LENGTHS[opcode]
            pc += if (step > 0) step else 1
        }
        return events
    }

    companion object {
        private const val NO_INDEX = -1

        fun descriptorToClassName(descriptor: String): String {
            return if (descriptor.startsWith("L") && descriptor.endsWith(";") && descriptor.length >= 3) {
                descriptor.substring(1, descriptor.length - 1).replace('/', '.')
            } else {
                descriptor.replace('/', '.')
            }
        }

        fun readUleb128(data: ByteArray, startOffset: Int): Pair<Int, Int> {
            var result = 0
            var shift = 0
            var pos = startOffset
            while (true) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            return result to pos
        }

        private fun decodeMutf8(data: ByteArray, startOffset: Int): String {
            val sb = StringBuilder()
            var pos = startOffset
            while (pos < data.size) {
                val a = data[pos++].toInt() and 0xFF
                if (a == 0) break
                if (a < 0x80) {
                    sb.append(a.toChar())
                } else if ((a and 0xE0) == 0xC0) {
                    val b = data[pos++].toInt() and 0xFF
                    sb.append((((a and 0x1F) shl 6) or (b and 0x3F)).toChar())
                } else if ((a and 0xF0) == 0xE0) {
                    val b = data[pos++].toInt() and 0xFF
                    val c = data[pos++].toInt() and 0xFF
                    sb.append((((a and 0x0F) shl 12) or ((b and 0x3F) shl 6) or (c and 0x3F)).toChar())
                } else {
                    sb.append('?')
                }
            }
            return sb.toString()
        }

        /**
         * Complete Dalvik opcode length table in 16-bit code units (index = 0x00..0xFF).
         * Unused opcodes default to 1.
         */
        val OPCODE_LENGTHS: IntArray = intArrayOf(
            // 0x00 - 0x0F
            1, 1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 1, 1, 1, 1, 1,
            // 0x10 - 0x1F
            1, 1, 1, 2, 3, 2, 2, 3, 5, 2, 2, 3, 2, 1, 1, 2,
            // 0x20 - 0x2F
            2, 1, 2, 2, 3, 3, 3, 1, 1, 2, 3, 3, 3, 2, 2, 2,
            // 0x30 - 0x3F
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1,
            // 0x40 - 0x4F
            1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0x50 - 0x5F
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0x60 - 0x6F
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3,
            // 0x70 - 0x7F
            3, 3, 3, 1, 3, 3, 3, 3, 3, 1, 1, 1, 1, 1, 1, 1,
            // 0x80 - 0x8F
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0x90 - 0x9F
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xA0 - 0xAF
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xB0 - 0xBF
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xC0 - 0xCF
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xD0 - 0xDF
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xE0 - 0xEF
            2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xF0 - 0xFF
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 4, 4, 3, 3, 2, 2
        )
    }
}
