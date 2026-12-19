package com.prism.githubclient.core

/**
 * 多账号纯逻辑（v0.15.0）：账号档案与保险库编解码。
 * 令牌只存在于加密保险库的 JSON 明文里（落盘前整体 AES-GCM 加密），
 * 本层只做结构变换，绝不打印/记录令牌。
 */
data class AccountProfile(
    val login: String,
    val kind: String, // device / pat
    val addedAt: Long = 0,
) {
    val id: String get() = login.lowercase()
    val kindLabel: String get() = if (kind == "device") "设备码登录 · 标准档" else "PAT 登录"
}

data class AccountVault(
    val accounts: List<AccountProfile> = emptyList(),
    /** login(lowercase) -> token，仅内存/加密文件内存在。 */
    val tokens: Map<String, String> = emptyMap(),
    val activeId: String? = null,
) {
    val active: AccountProfile? get() = accounts.firstOrNull { it.id == activeId }
    fun tokenOf(id: String): String? = tokens[id.lowercase()]

    /** 登录成功后写入/更新账号并设为当前（同账号重登只换令牌与方式）。 */
    fun upsert(login: String, kind: String, token: String, now: Long): AccountVault {
        val id = login.lowercase()
        val existing = accounts.firstOrNull { it.id == id }
        val profile = AccountProfile(login, kind, existing?.addedAt ?: now)
        val list = if (existing == null) accounts + profile
        else accounts.map { if (it.id == id) profile else it }
        return copy(accounts = list, tokens = tokens + (id to token), activeId = id)
    }

    /** 切换当前账号；不存在返回 null。 */
    fun switchTo(id: String): AccountVault? =
        if (accounts.any { it.id == id.lowercase() }) copy(activeId = id.lowercase()) else null

    /**
     * 移除账号（令牌一并删除）。移除的是当前账号时自动切到剩余第一个，
     * 无剩余则 activeId=null（回登录页）。
     */
    fun remove(id: String): AccountVault {
        val key = id.lowercase()
        val list = accounts.filter { it.id != key }
        val nextActive = if (activeId == key) list.firstOrNull()?.id else activeId
        return copy(accounts = list, tokens = tokens - key, activeId = nextActive)
    }
}

object AccountLogic {
    /** 账号隔离键：login 小写，只含 GitHub 用户名合法字符，可安全拼文件名。 */
    fun isolationKey(login: String): String =
        login.lowercase().filter { it.isLetterOrDigit() || it == '-' }.ifEmpty { "account" }

    /** 记录是否属于当前账号：空账号为旧版遗留记录，对所有账号可见（不丢数据）。 */
    fun belongsTo(recordAccount: String, activeLogin: String?): Boolean =
        recordAccount.isEmpty() || recordAccount.equals(activeLogin, ignoreCase = true)

    fun encode(vault: AccountVault): String = Json.objOf(
        "active" to vault.activeId,
        "accounts" to vault.accounts.map {
            Json.objOf(
                "login" to it.login, "kind" to it.kind, "addedAt" to it.addedAt,
                "token" to vault.tokens[it.id],
            )
        },
    ).render()

    /** 解码保险库；损坏条目跳过，active 指向不存在账号时回退第一个。 */
    fun decode(text: String): AccountVault {
        val root = runCatching { Json.parse(text) as? Json.Obj }.getOrNull()
            ?: return AccountVault()
        val profiles = mutableListOf<AccountProfile>()
        val tokens = mutableMapOf<String, String>()
        for (item in root.arr("accounts")) {
            val o = item as? Json.Obj ?: continue
            val login = o.str("login")?.takeIf { it.isNotBlank() } ?: continue
            val token = o.str("token")?.takeIf { it.isNotEmpty() } ?: continue
            val p = AccountProfile(login, o.str("kind") ?: "pat", o.long("addedAt") ?: 0)
            if (profiles.none { it.id == p.id }) profiles.add(p)
            tokens[p.id] = token
        }
        val activeRaw = root.str("active")?.lowercase()
        val active = if (profiles.any { it.id == activeRaw }) activeRaw
        else profiles.firstOrNull()?.id
        return AccountVault(profiles, tokens, active)
    }
}
