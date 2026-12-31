package com.prism.githubclient.core

/**
 * 启动降级纯逻辑（v0.31.1 闪退修复）：启动各初始化步骤独立成败，
 * 任一步失败只降级该功能并汇总提示，绝不阻断进主页/登录页。
 */
object StartupLogic {

    data class StepResult(val name: String, val error: String?) {
        val ok: Boolean get() = error == null
    }

    /** 执行一步初始化，捕获一切 Throwable（含 Error），失败返回错误摘要。 */
    fun runStep(name: String, block: () -> Unit): StepResult = try {
        block()
        StepResult(name, null)
    } catch (t: Throwable) {
        StepResult(name, summarize(t))
    }

    /** 异常摘要：类名 + 消息（截断），不含堆栈与敏感数据。 */
    fun summarize(t: Throwable): String {
        val msg = Redact.text(t.message).take(120).replace('\n', ' ')
        return if (msg.isBlank()) t.javaClass.simpleName
        else "${t.javaClass.simpleName}: $msg"
    }

    /** 汇总失败步骤为用户提示；全部成功返回 null。 */
    fun failureNotice(results: List<StepResult>): String? {
        val failed = results.filter { !it.ok }
        if (failed.isEmpty()) return null
        return "部分功能初始化失败已降级（" +
            failed.joinToString("、") { it.name } +
            "），可继续使用；重启应用或重新登录后重试。"
    }

    /** 是否可进主界面：令牌读取成功且非空才进主页，否则登录页。 */
    fun destination(token: String?): String =
        if (token.isNullOrBlank()) "login" else "shell"
}
