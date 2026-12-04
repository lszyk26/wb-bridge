package com.wbbridge.app.net

import com.wbbridge.app.account.Region

/** 上游的固定参数。改这里之前先确认上游没变。 */
object Wire {
    const val CN_CHAT_BASE = "https://copilot.tencent.com"
    const val GLOBAL_BASE = "https://www.workbuddy.ai"
    const val CN_ORIGIN = "https://www.codebuddy.cn"

    /** 国内版 CLI 的 UA。 */
    const val CLI_UA = "CLI/2.63.2 CodeBuddy/2.63.2"

    /** 国际版按 App 身份取模型目录。 */
    const val GLOBAL_APP_UA = "WorkBuddy/5.5.2"

    fun chatBase(region: Region): String =
        if (region == Region.GLOBAL) GLOBAL_BASE else CN_CHAT_BASE

    fun origin(region: Region): String =
        if (region == Region.GLOBAL) GLOBAL_BASE else CN_ORIGIN
}
