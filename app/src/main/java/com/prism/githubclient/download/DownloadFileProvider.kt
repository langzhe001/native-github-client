package com.prism.githubclient.download

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.prism.githubclient.core.DownloadLogic
import java.io.File
import java.io.FileNotFoundException

/**
 * 下载文件 Provider（零 AndroidX，自写 FileProvider 等价物）：
 * 只暴露 filesDir/downloads 下的文件，canonical 路径校验防穿越，
 * exported=false + grantUriPermissions，安装/打开/分享时临时授权。
 */
class DownloadFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun resolve(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("无上下文")
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != "downloads") {
            throw FileNotFoundException("路径不合法")
        }
        // 不再二次净化截断（长文件名会被截到对不上落盘名导致打不开）；
        // 只拒绝分隔符/控制字符/点段，再以 canonical 路径兜底防穿越与软链逃逸。
        val name = segments[1]
        if (name.isBlank() || name == "." || name == ".." ||
            name.any { it == '/' || it == '\\' || it.code < 0x20 || it.code == 0x7f }
        ) {
            throw FileNotFoundException("路径不合法")
        }
        val dir = File(ctx.filesDir, "downloads")
        val file = File(dir, name)
        val canonicalDir = dir.canonicalPath
        if (!file.canonicalPath.startsWith(canonicalDir + File.separator)) {
            throw FileNotFoundException("路径穿越拒绝")
        }
        if (!file.isFile) throw FileNotFoundException("文件不存在")
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("只读")
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String =
        DownloadLogic.mimeOf(uri.lastPathSegment ?: "")

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor {
        val file = resolve(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.prism.githubclient.files"
    }
}
