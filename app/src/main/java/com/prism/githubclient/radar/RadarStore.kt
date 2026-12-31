package com.prism.githubclient.radar

import android.content.Context
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.RadarConfig
import com.prism.githubclient.core.RadarEvent
import com.prism.githubclient.core.RadarLogic
import com.prism.githubclient.auth.TokenStore
import com.prism.githubclient.core.RadarState
import java.io.File

/**
 * 更新雷达持久化：配置 + 基线 + 最近事件，按账号分文件存 noBackup 目录
 * （radar-<账号>.json，v0.15.0 多账号隔离；旧 radar.json 由首个账号接管）。
 * 内容只有仓库名与事件标题，无令牌无密钥（令牌仍只在 TokenStore 加密存）。
 */
object RadarStore {
    private val lock = Any()
    @Volatile private var loaded = false
    private var loadedAccount: String? = null
    private var file: File? = null
    var config: RadarConfig = RadarConfig()
        private set
    var state: RadarState = RadarState()
        private set
    var events: List<RadarEvent> = emptyList()
        private set

    /**
     * 按当前账号初始化；账号变化时重新加载该账号的雷达文件。
     * accountLogin 为空时解析当前活跃账号（启动/开机/保存/我的页等
     * 无参调用都落到正确账号文件，不再误读旧 radar.json 并把
     * 配置/基线写回旧文件，导致基线永不推进、重复提醒）。
     */
    fun init(context: Context, accountLogin: String? = null) {
        synchronized(lock) {
            val login = accountLogin
                ?: runCatching { TokenStore(context).vault().active?.login }.getOrNull()
            val key = login?.let {
                com.prism.githubclient.core.AccountLogic.isolationKey(it)
            }
            if (loaded && loadedAccount == key) return
            loaded = false
            config = RadarConfig(); state = RadarState(); events = emptyList()
            file = if (key == null) File(context.noBackupFilesDir, "radar.json")
            else File(context.noBackupFilesDir, "radar-$key.json").also { target ->
                val legacy = File(context.noBackupFilesDir, "radar.json")
                if (!target.exists() && legacy.exists()) legacy.renameTo(target)
            }
            loadedAccount = key
            runCatching {
                val f = file!!
                if (f.exists()) {
                    val root = Json.parse(f.readText()) as? Json.Obj
                    config = RadarLogic.decodeConfig(root?.obj("config"))
                    state = RadarLogic.decodeState(root?.obj("state"))
                    events = RadarLogic.trimEvents(
                        root?.arr("events")?.mapNotNull { (it as? Json.Obj)?.let(RadarEvent::fromJson) }
                            ?: emptyList()
                    )
                }
            }
            loaded = true
        }
    }

    /** 移除账号时删除其雷达文件。 */
    fun clearAccount(context: Context, accountLogin: String) {
        synchronized(lock) {
            val key = com.prism.githubclient.core.AccountLogic.isolationKey(accountLogin)
            File(context.noBackupFilesDir, "radar-$key.json").delete()
            if (loadedAccount == key) {
                loaded = false; loadedAccount = null; file = null
                config = RadarConfig(); state = RadarState(); events = emptyList()
            }
        }
    }

    fun saveConfig(context: Context, c: RadarConfig) {
        init(context)
        synchronized(lock) { config = c; persistLocked() }
    }

    fun saveAll(context: Context, c: RadarConfig, s: RadarState, newEvents: List<RadarEvent>) {
        init(context)
        synchronized(lock) {
            config = c
            state = s
            if (newEvents.isNotEmpty()) events = RadarLogic.trimEvents(newEvents + events)
            persistLocked()
        }
    }

    fun clearEvents(context: Context) {
        init(context)
        synchronized(lock) { events = emptyList(); persistLocked() }
    }

    private fun persistLocked() {
        val f = file ?: return
        runCatching {
            val root = Json.objOf(
                "config" to RadarLogic.encodeConfig(config),
                "state" to RadarLogic.encodeState(state),
                "events" to events.map { it.toJson() },
            )
            val tmp = File(f.parentFile, "radar.json.tmp")
            tmp.writeText(root.render())
            if (!tmp.renameTo(f)) { f.writeText(root.render()); tmp.delete() }
        }
    }
}
