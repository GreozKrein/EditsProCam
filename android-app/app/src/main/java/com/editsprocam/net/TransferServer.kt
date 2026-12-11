package com.editsprocam.net

import android.content.Context
import android.media.MediaMetadataRetriever
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.http.content.*
import io.ktor.server.plugins.partialcontent.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.net.ServerSocket
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable
data class FileInfo(val kind: String, val name: String, val size: Long, val width: Int, val height: Int, val durationMs: Long)

/** Serves raw takes + exports over the LAN. kind = "takes" | "exports". */
class TransferServer(private val ctx: Context, private val dirs: Map<String, File>) {
    private var server: ApplicationEngine? = null

    fun start(): String? {
        if (server != null) return null
        val ip = Wifi.ip(ctx) ?: return null
        val port = (8080..8099).firstOrNull { runCatching { ServerSocket(it).close() }.isSuccess } ?: return null
        server = embeddedServer(CIO, port = port, host = ip) {
            install(PartialContent)
            routing {
                get("/") { call.respondText(PAGE, ContentType.Text.Html) }
                get("/api/files") { call.respondText(Http.json.encodeToString(list()), ContentType.Application.Json) }
                get("/file/{kind}/{name}") {
                    val f = resolve(call.parameters["kind"], call.parameters["name"])
                    if (f == null) call.respond(HttpStatusCode.NotFound)
                    else {
                        call.response.header(HttpHeaders.ContentDisposition, "inline; filename=\"${f.name}\"")
                        call.respondFile(f)
                    }
                }
                get("/zip") {
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"EditsProCam-clips.zip\"")
                    call.respondOutputStream(ContentType.Application.Zip) {
                        ZipOutputStream(this).use { z ->
                            z.setLevel(Deflater.NO_COMPRESSION)
                            dirs.forEach { (kind, dir) ->
                                dir.listFiles { f -> f.extension == "mp4" }?.forEach { f ->
                                    z.putNextEntry(ZipEntry("$kind/${f.name}"))
                                    f.inputStream().use { it.copyTo(z) }
                                    z.closeEntry()
                                }
                            }
                        }
                    }
                }
            }
        }.also { it.start(wait = false) }
        return "http://$ip:$port"
    }

    fun stop() { server?.stop(200, 500); server = null }

    private fun resolve(kind: String?, name: String?): File? {
        val dir = dirs[kind] ?: return null
        if (name.isNullOrBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) return null
        return File(dir, name).takeIf { it.isFile }
    }

    private fun list(): List<FileInfo> = dirs.flatMap { (kind, dir) ->
        dir.listFiles { f -> f.extension == "mp4" }.orEmpty().sortedByDescending { it.lastModified() }.map { f ->
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(f.absolutePath)
                fun k(key: Int) = r.extractMetadata(key)?.toLongOrNull() ?: 0L
                val rot = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                val w = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
                val h = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                val swap = rot == 90L || rot == 270L
                FileInfo(kind, f.name, f.length(), if (swap) h else w, if (swap) w else h, k(MediaMetadataRetriever.METADATA_KEY_DURATION))
            } catch (_: Exception) {
                FileInfo(kind, f.name, f.length(), 0, 0, 0)
            } finally { r.release() }
        }
    }

    private companion object {
        // No dollar signs / template literals in the JS: this is a Kotlin raw string.
        val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>EditsProCam Transfer</title>
<style>
body{margin:0;background:#0A0A0C;color:#fff;font-family:system-ui,sans-serif;padding:24px}
h1 span{color:#FF2A6D}
.top{display:flex;align-items:center;gap:16px;margin-bottom:20px}
a.btn{background:#FF2A6D;color:#fff;text-decoration:none;padding:10px 18px;border-radius:999px;font-weight:600}
a.btn.ghost{background:transparent;border:1px solid rgba(255,255,255,.2)}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:16px}
.card{background:rgba(20,20,24,.82);border:1px solid rgba(255,255,255,.12);border-radius:20px;padding:12px}
video{width:100%;border-radius:12px;background:#000;aspect-ratio:9/16;object-fit:contain}
small{color:rgba(255,255,255,.6)}
h3{font-size:14px;word-break:break-all;margin:10px 0 4px}
</style></head><body>
<div class="top"><h1>Edits<span>ProCam</span> Transfer</h1><a class="btn" href="/zip">Download All (.zip)</a></div>
<div id="g" class="grid"></div>
<script>
function mb(b){return (b/1048576).toFixed(1)+' MB'}
function dur(ms){var s=Math.round(ms/1000);return Math.floor(s/60)+':'+('0'+(s%60)).slice(-2)}
fetch('/api/files').then(function(r){return r.json()}).then(function(l){
  var g=document.getElementById('g');
  if(!l.length){g.textContent='No clips yet.';return}
  l.forEach(function(f){
    var u='/file/'+f.kind+'/'+encodeURIComponent(f.name);
    var d=document.createElement('div');d.className='card';
    d.innerHTML='<video controls preload="metadata" src="'+u+'"></video><h3>'+f.name+'</h3><small>'+f.kind+' · '+mb(f.size)+' · '+f.width+'x'+f.height+' · '+dur(f.durationMs)+'</small><p><a class="btn ghost" download href="'+u+'">Download</a></p>';
    g.appendChild(d);
  });
});
</script></body></html>
""".trimIndent()
    }
}
