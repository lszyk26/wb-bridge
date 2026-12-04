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
                "global", "intl", "international", "overseas" -> GLOBAL
                "cn", "china", "domestic", "mainland" -> CN
                else -> fallback
            }

        /** 传 URL、host 或路径都行，只看里面有没有国际版域名。 */
        fun ofDomain(domain: String?): Region {
            val value = domain?.trim()?.lowercase().orEmpty()
            return if (value.contains("workbuddy.ai")) GLOBAL else CN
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
        /** 可能装 token 的键；大小写、下划线、连字符写法都认。 */
        private val TOKEN_KEYS = arrayOf(
            "accessToken", "access_token", "access-token",
            "token", "authorization", "auth", "credential",
        )

        private val DOMAIN_KEYS = arrayOf(
            "domain", "host", "baseUrl", "base_url", "apiBase", "api_base", "endpoint",
        )

        private val UID_KEYS = arrayOf(
            "uid", "userId", "user_id", "sub", "accountId", "account_id",
            "uin", "openId", "open_id",
        )

        /**
         * 从任意形状的对象里抠一个账号出来。字段名不区分大小写，token 允许带
         * `Bearer ` 前缀；uid / 过期时间缺了就翻 JWT payload。
         */
        fun fromJson(obj: JSONObject, hint: Region? = null, keyHint: String? = null): Account? {
            val token = obj.firstString(*TOKEN_KEYS).stripBearer()
            // 泛解析会碰到很多普通字段，太短的值不当成 token，避免把计数、名字之类收进来。
            if (token.length < 20) return null

            val domain = hostOf(obj.firstString(*DOMAIN_KEYS))
            val region = when {
                obj.has("region") -> Region.parse(obj.optString("region"), hint ?: Region.ofDomain(domain))
                domain.isNotBlank() -> Region.ofDomain(domain)
                else -> hint ?: Region.CN
            }

            val claims = Jwt.claims(token)
            val uid = obj.firstString(*UID_KEYS)
                .ifBlank { claims?.optString("sub").orEmpty() }
                .ifBlank { keyHint.orEmpty() }
            val expiresAt = obj.firstLong(
                "expiresAt", "expires_at", "expireAt", "expire_at",
                "expiry", "expireTime", "expire_time", "expires",
            ).takeIf { it > 0L } ?: (claims?.optLong("exp", 0L) ?: 0L)
            val nickname = obj.firstString(
                "nickname", "nickName", "name", "displayName", "display_name",
                "userName", "user_name", "email",
            )
            val enterprise = obj.firstString("enterpriseId", "enterprise_id", "entId", "tenantId", "tenant_id")
            val id = obj.firstString("id", "accountId", "account_id").ifBlank {
                if (uid.isNotBlank()) "${region.name}:${uid.take(8)}" else "${region.name}:${token.hashCode()}"
            }

            return Account(
                id = id,
                region = region,
                accessToken = token,
                refreshToken = obj.firstString("refreshToken", "refresh_token").stripBearer(),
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

        private fun hostOf(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return ""
            val scheme = value.indexOf("://")
            if (scheme >= 0) value = value.substring(scheme + 3)
            return value.substringBefore('/').substringBefore('?').substringBefore('#').trim()
        }

        /** 先按给定名字取，取不到再忽略大小写扫一遍。 */
        private fun JSONObject.firstString(vararg keys: String): String {
            for (key in keys) {
                val value = optString(key).trim()
                if (value.isNotEmpty()) return value
            }
            val wanted = keys.mapTo(HashSet()) { it.lowercase() }
            val names = keys()
            while (names.hasNext()) {
                val name = names.next()
                if (name.trim().lowercase() !in wanted) continue
                val value = optString(name).trim()
                if (value.isNotEmpty()) return value
            }
            return ""
        }

        private fun JSONObject.firstLong(vararg keys: String): Long {
            for (key in keys) {
                val value = optLong(key, 0L)
                if (value > 0L) return value
            }
            return 0L
        }
    }
}

/** `Authorization: Bearer xxx` 里的值只留 token 本身。 */
internal fun String.stripBearer(): String {
    val value = trim()
    return if (value.startsWith("Bearer ", ignoreCase = true)) value.substring(7).trim() else value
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
