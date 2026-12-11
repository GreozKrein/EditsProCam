package com.editsprocam.net

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.editsprocam.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

@Serializable
data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val changelog: String = "", val publishedAt: String = "")

object Http {
    val client = OkHttpClient()
    val json = Json { ignoreUnknownKeys = true }
}

object Updater {
    /** Returns the remote release only if it is newer than this build; null on any failure. */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${BuildConfig.PORTAL_BASE_URL}/api/latest.json").build()
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                Http.json.decodeFromString<UpdateInfo>(r.body!!.string()).takeIf { it.versionCode > BuildConfig.VERSION_CODE }
            }
        }.getOrNull()
    }

    suspend fun download(ctx: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "update.apk")
        Http.client.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            val total = r.body!!.contentLength().coerceAtLeast(1)
            var done = 0L
            r.body!!.byteStream().use { i ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        onProgress(done.toFloat() / total)
                    }
                }
            }
        }
        out
    }

    fun install(ctx: Context, apk: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
