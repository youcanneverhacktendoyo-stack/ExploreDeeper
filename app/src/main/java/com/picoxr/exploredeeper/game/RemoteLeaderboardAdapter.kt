package com.picoxr.exploredeeper.game

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Production [OnlineLeaderboardAdapter] talking to the public leaderboard.
 *  https://leaderboard.deyes.online — FastAPI + SQLite behind deyes.caddy SNI.
 *  Caller is responsible for dispatching on a background dispatcher. */
class RemoteLeaderboardAdapter(
    private val baseUrl: String = "https://leaderboard.deyes.online",
) : OnlineLeaderboardAdapter {

    init {
        require(baseUrl.startsWith("https://")) { "RemoteLeaderboardAdapter requires HTTPS" }
    }

    private enum class HttpMethod { GET, POST }

    override fun upload(record: ScoreRecord): Result<Unit> = runCatching {
        val payload = JSONObject().apply {
            put("nickname", record.nickname)
            put("maximumDepth", record.maximumDepth)
            put("score", record.score)
            put("inputMode", record.inputMode.name)
            put("timestampMillis", record.timestampMillis)
            put("courseSeed", record.courseSeed)
            put("verified", record.verified)
            if (record.userId.isNotBlank()) put("userId", record.userId)
            if (record.avatarUrl.isNotBlank()) put("avatarUrl", record.avatarUrl)
        }.toString()

        val (status, body) = request(
            path = "/api/leaderboard/upload",
            method = HttpMethod.POST,
            body = payload,
        )
        if (status !in 200..299) {
            Log.w(TAG, "upload failed status=$status body=$body")
            throw IllegalStateException("HTTP $status: ${body.take(200)}")
        }
        Log.d(TAG, "upload ok: $body")
        Unit
    }.onFailure { Log.e(TAG, "upload exception", it) }

    override fun globalTop(limit: Int): Result<List<ScoreRecord>> = runCatching {
        val capped = limit.coerceIn(1, 200)
        val (status, body) = request(
            path = "/api/leaderboard/top?limit=$capped",
            method = HttpMethod.GET,
        )
        if (status !in 200..299) {
            Log.w(TAG, "globalTop failed status=$status body=$body")
            throw IllegalStateException("HTTP $status: ${body.take(200)}")
        }
        parseRecordList(body)
    }.onFailure { Log.e(TAG, "globalTop exception", it) }

    private fun request(
        path: String,
        method: HttpMethod,
        body: String? = null,
    ): Pair<Int, String> {
        val connection = (URL(baseUrl + path).openConnection() as HttpsURLConnection).apply {
            requestMethod = method.name
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doInput = true
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Content-Length", body.length.toString())
            }
        }
        connection.setRequestProperty("Accept", "application/json")
        return try {
            if (body != null) OutputStreamWriter(connection.outputStream).use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val resp = if (stream != null)
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() } else ""
            status to resp
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRecordList(json: String): List<ScoreRecord> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ScoreRecord(
                nickname = o.optString("nickname"),
                maximumDepth = o.optInt("maximumDepth"),
                score = o.optInt("score"),
                inputMode = try {
                    JumpInputMode.valueOf(o.optString("inputMode", "BUTTON"))
                } catch (_: IllegalArgumentException) { JumpInputMode.BUTTON },
                timestampMillis = o.optLong("timestampMillis"),
                courseSeed = o.optLong("courseSeed"),
                verified = o.optBoolean("verified"),
                pendingUpload = false,
                userId = o.optString("userId", ""),
                avatarUrl = o.optString("avatarUrl", ""),
            )
        }
    }

    companion object {
        private const val TAG = "RemoteLeaderboard"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 10_000
    }
}
