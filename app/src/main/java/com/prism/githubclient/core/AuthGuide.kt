package com.prism.githubclient.core

/**
 * 登录失效引导（v0.20.2）：401 时全站统一给「重新登录 + 切换账号」入口，
 * 不许只显示红色提示把用户晾在空白页（大王真机反馈）。
 * 纯逻辑：判定与文案在此，视图层只按此渲染按钮。
 */
object AuthGuide {
    const val RELOGIN_LABEL = "重新登录"
    const val SWITCH_LABEL = "切换账号"

    /** 只有 401 算登录失效；限流/其他错误不走失效引导。 */
    fun isAuthExpired(status: Int?): Boolean = status == 401

    /** 失效态必须提供的动作，顺序即按钮顺序（主按钮在前）。 */
    fun actions(status: Int?): List<String> =
        if (isAuthExpired(status)) listOf(RELOGIN_LABEL, SWITCH_LABEL) else emptyList()
}
