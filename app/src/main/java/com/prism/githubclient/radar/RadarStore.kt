package com.prism.githubclient.radar

import android.content.Context
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.RadarConfig
import com.prism.githubclient.core.RadarEvent
import com.prism.githubclient.core.RadarLogic
import com.prism.githubclient.core.RadarState
import java.io.File

/**
 * 更新雷达持久化：配置 + 基线 + 最近事件，存 noBackup 目录单文件。
 * 内容只有仓库名与事件标题，无令牌无密钥（令牌仍只在 TokenStore 加密存）。
 */
object RadarStore {
    private val lock = Any()
    @Volatile private var loaded = false
    private var file: File? = null
    var config: RadarConfig = RadarConfig()
        private set
    var state: RadarState = RadarState()
        private set
    var events: List<RadarEvent> = emptyList()
        private set

    fun init(context: Context) {
        synchronized(lock) {
            if (loaded) return
            file = File(context.noBackupFilesDir, "radar.json")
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
