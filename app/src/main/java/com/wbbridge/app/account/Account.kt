package com.wbbridge.app.account

import android.util.Base64
import org.json.JSONObject

/** 两套独立的账号体系，各有各的 host 和 token。 */
enum class Region(val label: String, val slug: String) {
    CN("国内版", "cn"),
    GLOBAL("国际版", "global");

    companion object {
        fun parse(raw: String?, fallback: Region = CN): Region =
            when (raw?.trim()?.lowercase().orEmpty()) {
                "global", "intl", "international" -> GLOBAL
                "cn", "china", "domestic" -> CN
                else -> fallback
            }

        fun ofDomain(domain: String?): Region {
            val value = domain?.trim()?.lowercase().orEmpty()
            return if (value == "workbuddy.ai" || value.endsWith(".workbuddy.ai")) GLOBAL else CN
        }
    }
}

/**
 * 一份账号。id 由 region + uid 决定，所以重复导入是更新而不是新增；没有 uid 时退化到
 * token 摘要，保证同一条 token 仍然落到同一个 id 上。
 */
data class Account(
    val id: String,
    val region: Region,
    val accessToken: String,
    val refreshToken: String = "",
    val expiresAt: Long = 0L,
    val uid: String = "",
    val nickname: String = "",
    val domain: String = "",
    val enterpriseId: String? = null,
    val source: String = "import",
) {
    val label: String
        get() = nickname.ifBlank { uid.take(8) }.ifBlank { id.take(12) }

    /** 上游有的字段是秒、有的是毫秒，这里统一成毫秒。 */
    val expiresAtMillis: Long
        get() = when {
            expiresAt <= 0L -> 0L
            expiresAt > 100_000_000_000L -> expiresAt
            else -> expiresAt * 1000L
        }

    val expired: Boolean
        get() = expiresAtMillis > 0L && expiresAtMillis <= System.currentTimeMillis()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("region", region.slug)
        put("accessToken", accessToken)
        put("refreshToken", refreshToken)
        put("expiresAt", expiresAt)
        put("uid", uid)
        put("nickname", nickname)
        put("domain", domain)
        put("enterpriseId", enterpriseId.orEmpty())
        put("source", source)
    }

    companion object {
        fun fromJson(obj: JSONObject, hint: Region? = null): Account? {
            val token = obj.firstString("accessToken", "access_token", "token")
            // 泛解析会碰到很多普通字段，太短的值不当成 token，避免把计数、名字之类收进来。
            if (token.length < 20) return null

            val domain = obj.firstString("domain", "host")
            val region = when {
                obj.has("region") -> Region.parse(obj.optString("region"), hint ?: Region.ofDomain(domain))
                domain.isNotBlank() -> Region.ofDomain(domain)
                else -> hint ?: Region.CN
            }

            val claims = Jwt.claims(token)
            val uid = obj.firstString("uid", "userId", "user_id", "sub")
                .ifBlank { claims?.optString("sub").orEmpty() }
            val storedExpiry = obj.optLong(
                "expiresAt",
                obj.optLong("expires_at", obj.optLong("expiry", 0L)),
            )
            val expiresAt = if (storedExpiry > 0L) storedExpiry else (claims?.optLong("exp", 0L) ?: 0L)
            val nickname = obj.firstString("nickname", "name", "displayName", "display_name")
            val enterprise = obj.firstString("enterpriseId", "enterprise_id", "entId")
            val id = obj.firstString("id", "accountId", "account_id").ifBlank {
                if (uid.isNotBlank()) "${region.name}:${uid.take(8)}" else "${region.name}:${token.hashCode()}"
            }

            return Account(
                id = id,
                region = region,
                accessToken = token,
                refreshToken = obj.firstString("refreshToken", "refresh_token"),
                expiresAt = expiresAt,
                uid = uid,
                nickname = nickname,
                domain = domain,
                enterpriseId = enterprise.ifBlank { null },
                source = obj.optString("source").ifBlank { "import" },
            )
        }

        /** 授权登录拿到的 token 是 JWT，uid 和过期时间直接从 payload 里读。 */
        fun uidFromToken(token: String): String = Jwt.claims(token)?.optString("sub").orEmpty()

        fun expiryFromToken(token: String): Long = Jwt.claims(token)?.optLong("exp", 0L) ?: 0L

        private fun JSONObject.firstString(vararg keys: String): String =
            keys.firstNotNullOfOrNull { key -> optString(key).trim().takeIf { it.isNotEmpty() } }.orEmpty()
    }
}

/** 从 JWT 里补 uid / 过期时间；解不开就当没有。 */
private object Jwt {
    fun claims(token: String): JSONObject? {
        val parts = token.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val payload = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            JSONObject(String(payload, Charsets.UTF_8))
        }.getOrNull()
    }
}
