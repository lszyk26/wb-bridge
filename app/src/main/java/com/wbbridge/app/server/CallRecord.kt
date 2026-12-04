package com.wbbridge.app.server

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 一次对话调用的结果。
 *
 * [credits] 为 null 表示上游这次没返回积分字段——不是「0」，更不是「免费」。
 */
data class CallRecord(
    val at: Long,
    val model: String,
    val account: String,
    val prompt: Int,
    val completion: Int,
    val credits: Double?,
    val durationMs: Long,
    val ok: Boolean,
    val detail: String = "",
) {
    val totalTokens: Int get() = prompt + completion

    fun toJson(): JSONObject = JSONObject().apply {
        put("at", at)
        put("model", model)
        put("account", account)
        put("prompt", prompt)
        put("completion", completion)
        put("credits", credits ?: JSONObject.NULL)
        put("durationMs", durationMs)
        put("ok", ok)
        put("detail", detail)
    }

    companion object {
        fun fromJson(obj: JSONObject) = CallRecord(
            at = obj.optLong("at"),
            model = obj.optString("model"),
            account = obj.optString("account"),
            prompt = obj.optInt("prompt"),
            completion = obj.optInt("completion"),
            credits = if (obj.isNull("credits")) null else obj.optDouble("credits").takeUnless { it.isNaN() },
            durationMs = obj.optLong("durationMs"),
            ok = obj.optBoolean("ok", true),
            detail = obj.optString("detail"),
        )
    }
}

/**
 * 调用记录：内存里给界面看，磁盘上留最近 500 条。
 *
 * 只记对话请求，不记 /v1/models 和健康检查——那些不是“调用”。
 */
object CallLog {

    private const val FILE = "records.json"
    private const val LIMIT = 500

    private val lock = Any()
    private var loaded = false

    var records by mutableStateOf<List<CallRecord>>(emptyList())
        private set

    fun load(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val file = File(context.filesDir, FILE)
            if (!file.exists()) return
            val text = runCatching { file.readText() }.getOrNull() ?: return
            val array = runCatching { JSONArray(text) }.getOrNull() ?: return
            val list = ArrayList<CallRecord>(array.length())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { list.add(CallRecord.fromJson(it)) }
            }
            records = list
        }
    }

    fun add(context: Context, record: CallRecord) {
        synchronized(lock) {
            val next = (listOf(record) + records).take(LIMIT)
            records = next
            persist(context, next)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            records = emptyList()
            persist(context, emptyList())
        }
    }

    private fun persist(context: Context, list: List<CallRecord>) {
        runCatching {
            val array = JSONArray()
            list.forEach { array.put(it.toJson()) }
            File(context.filesDir, FILE).writeText(array.toString())
        }
    }
}
