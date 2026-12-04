package com.wbbridge.app.account

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * 账号 JSON 的读取与写出。
 *
 * 读取不定 schema：递归扫一遍文档，任何层级出现 token 字段就收一个账号；纯 JWT
 * 字符串也能认。`cn` / `global` 这类分区键会把分区传给下层，所以 {"cn":[…]} 这种
 * 写法不需要特别处理。坏条目不会阻止整次导入，重复的会单独计数。
 */
object AccountJson {

    data class Result(val accounts: List<Account>, val skipped: Int = 0, val fatal: String? = null)

    fun parse(text: String, hint: Region? = null): Result {
        val cleaned = text.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return Result(emptyList(), fatal = "内容是空的")

        val root = runCatching { JSONTokener(cleaned).nextValue() }.getOrElse {
            return Result(emptyList(), fatal = "JSON 解析失败：${it.message ?: "格式错误"}")
        }

        val found = ArrayList<Account>()
        scan(root, hint, found)
        if (found.isEmpty()) {
            return Result(emptyList(), fatal = "没有识别到账号：需要有 accessToken / token 字段，或 JWT 字符串")
        }

        val unique = ArrayList<Account>(found.size)
        val seen = HashSet<String>()
        var skipped = 0
        for (account in found) {
            if (seen.add(account.id)) unique.add(account) else skipped++
        }
        return Result(unique, skipped)
    }

    private fun scan(value: Any?, hint: Region?, out: MutableList<Account>) {
        when (value) {
            is JSONObject -> scanObject(value, hint, out)
            is JSONArray -> for (index in 0 until value.length()) scan(value.opt(index), hint, out)
            is String -> tokenOf(value, hint)?.let(out::add)
        }
    }

    private fun scanObject(obj: JSONObject, hint: Region?, out: MutableList<Account>) {
        Account.fromJson(obj, hint)?.let {
            out.add(it)
            return
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            scan(obj.opt(key), regionHint(key, hint), out)
        }
    }

    private fun regionHint(key: String, hint: Region?): Region? =
        when (key.trim().lowercase()) {
            "cn", "china", "domestic" -> Region.CN
            "global", "intl", "international" -> Region.GLOBAL
            else -> hint
        }

    private fun tokenOf(raw: String, hint: Region?): Account? {
        val token = raw.trim()
        if (!looksLikeJwt(token)) return null
        return Account.fromJson(JSONObject().put("accessToken", token), hint)
    }

    private fun looksLikeJwt(value: String): Boolean {
        val parts = value.split('.')
        return parts.size == 3 && parts[0].startsWith("eyJ") && value.length in 40..4096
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
