package io.github.xkkabishou.vtgoogle.walletpass

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 在本机保存近期解析的行程卡片，以便用户重新打开。 */
object PassHistoryStore {

    private const val FILE_NAME = "wallet_pass_history.json"
    private const val MAX_ITEMS = 15

    data class Entry(
        val serialNumber: String,
        val kind: PassKind,
        val title: String,
        val subtitle: String,
        val pkpassFileName: String,
        val timestampMs: Long
    )

    @Synchronized
    fun record(context: Context, pass: TripPass, file: File) {
        val current = list(context).filterNot { it.serialNumber == pass.serialNumber }.toMutableList()
        val subtitle = buildString {
            append("${pass.originLabel} → ${pass.destinationLabel}")
            if (pass.gate.isNotEmpty()) append(" · 口 ${pass.gate}")
            if (pass.seat.isNotEmpty()) append(" · ${pass.seat}")
            if (pass.departureTime.isNotEmpty()) append(" · ${pass.departureTime}")
        }
        current.add(
            0,
            Entry(
                serialNumber = pass.serialNumber,
                kind = pass.kind,
                title = "${pass.tripNumber} (${pass.organizationName})",
                subtitle = subtitle,
                pkpassFileName = file.name,
                timestampMs = System.currentTimeMillis()
            )
        )
        save(context, current.take(MAX_ITEMS))
    }

    @Synchronized
    fun list(context: Context): List<Entry> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val kind = runCatching { PassKind.valueOf(obj.optString("kind")) }
                        .getOrDefault(PassKind.FLIGHT)
                    add(
                        Entry(
                            serialNumber = obj.optString("serialNumber"),
                            kind = kind,
                            title = obj.optString("title"),
                            subtitle = obj.optString("subtitle"),
                            pkpassFileName = obj.optString("pkpassFileName"),
                            timestampMs = obj.optLong("timestampMs")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun save(context: Context, entries: List<Entry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("serialNumber", e.serialNumber)
                    put("kind", e.kind.name)
                    put("title", e.title)
                    put("subtitle", e.subtitle)
                    put("pkpassFileName", e.pkpassFileName)
                    put("timestampMs", e.timestampMs)
                }
            )
        }
        runCatching {
            File(context.filesDir, FILE_NAME).writeText(arr.toString())
        }
    }
}
