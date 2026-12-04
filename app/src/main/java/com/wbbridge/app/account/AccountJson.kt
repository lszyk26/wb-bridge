package com.wbbridge.app.account

import org.json.JSONArray
import org.json.JSONObject

/**
 * 账号 JSON 的读取与写出。
 *
 * 读取刻意宽容：导出包、裸数组、单对象、纯 token 数组都收，字段名常见的几种写法都认。
 * 导入是演示流程的第一步，卡在格式上比放过一个坏条目更糟——坏条目会单独标出来。
 */
object AccountJson {

    data class Item(val account: Account?, val error: String?)

    data class Result(val items: List<Item>, val fatal: String? = null) {
        val accounts: List<Account> get() = items.mapNotNull { it.account }
        val invalid: Int get() = items.count { it.error != null }
    }

    fun parse(text: String, hint: Region? = null): Result {
        val cleaned = text.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return Result(emptyList(), "文件是空的")
        return runCatching {
            when (cleaned.first()) {
                '[' -> finish(parseArray(JSONArray(cleaned), hint))
                '{' -> finish(parseObject(JSONObject(cleaned), hint))
                else -> Result(emptyList(), "不是 JSON：开头应当是 { 或 [")
            }
        }.getOrElse { Result(emptyList(), "JSON 解析失败：${it.message ?: "格式错误"}") }
    }

    private fun parseObject(root: JSONObject, hint: Region?): List<Item> {
        root.optJSONArray("accounts")?.let { return parseArray(it, hint) }

        val sections = ArrayList<Item>()
        listOf("cn" to Region.CN, "global" to Region.GLOBAL).forEach { (key, region) ->
            root.optJSONArray(key)?.let { sections += parseArray(it, region) }
        }
        if (sections.isNotEmpty()) return sections

        return listOf(itemOf(root, hint))
    }

    private fun parseArray(array: JSONArray, hint: Region?): List<Item> =
        (0 until array.length()).map { index ->
            when (val value = array.opt(index)) {
                is JSONObject -> itemOf(value, hint)
                is String -> itemOf(JSONObject().put("accessToken", value.trim()), hint)
                else -> Item(null, "第 ${index + 1} 项不是对象或字符串")
            }
        }

    private fun itemOf(obj: JSONObject, hint: Region?): Item {
        val account = Account.fromJson(obj, hint) ?: return Item(null, "缺少 accessToken")
        return Item(account, null)
    }

    /** 同一文件里重复的账号只保留第一条，后面的标成跳过。 */
    private fun finish(items: List<Item>): Result {
        val seen = HashSet<String>()
        val deduped = items.map { item ->
            val account = item.account ?: return@map item
            if (seen.add(account.id)) item else Item(null, "与前面的账号重复（${account.id}）")
        }
        return Result(deduped)
    }

    fun export(accounts: List<Account>): String {
        val array = JSONArray()
        accounts.forEach { array.put(it.toJson()) }
        return JSONObject().apply {
            put("version", 1)
            put("exportedAt", java.time.Instant.now().toString())
            put("accounts", array)
        }.toString(2)
    }
}
