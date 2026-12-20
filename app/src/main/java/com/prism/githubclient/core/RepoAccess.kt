package com.prism.githubclient.core

/**
 * 仓库权限显隐（v0.22.0）：不是自己的仓库不显示做不了的管理入口。
 * 依据 API permissions（admin/push/pull）与 owner 判断；权限未知时
 * 非 owner 按只读处理（宁可少显，不摆假入口），owner 全显。
 */
object RepoAccess {
    data class Perms(val admin: Boolean, val push: Boolean, val pull: Boolean)

    fun resolve(owner: String, currentLogin: String?, perms: Perms?): Perms {
        if (currentLogin != null && owner.equals(currentLogin, ignoreCase = true)) {
            return Perms(admin = true, push = true, pull = true)
        }
        if (perms != null) return Perms(perms.admin, perms.push || perms.admin, true)
        return Perms(admin = false, push = false, pull = true)
    }

    /** 管理面入口（设置/Secrets/高级/安全/长尾/Dependabot Secrets）需 admin。 */
    fun showAdmin(p: Perms): Boolean = p.admin

    /** 写面入口（上传/Codespaces 创建）需 push。 */
    fun showWrite(p: Perms): Boolean = p.push
}
