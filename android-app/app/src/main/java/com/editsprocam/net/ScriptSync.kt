package com.editsprocam.net

import com.editsprocam.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request

@Serializable
data class RemoteScript(val id: String, val title: String = "", val body: String, val updatedAt: Long = 0)

@Serializable
private data class ScriptsResponse(val scripts: List<RemoteScript>)

object ScriptSync {
    /** Pulls all scripts from the portal using the PIN as bearer token. Throws with a readable message on failure. */
    suspend fun pull(pin: String): List<RemoteScript> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${BuildConfig.PORTAL_BASE_URL}/api/scripts").header("Authorization", "Bearer $pin").build()
        Http.client.newCall(req).execute().use { r ->
            if (r.code == 401) error("Wrong PIN")
            if (!r.isSuccessful) error("Portal error ${r.code}")
            Http.json.decodeFromString<ScriptsResponse>(r.body!!.string()).scripts
        }
    }
}
