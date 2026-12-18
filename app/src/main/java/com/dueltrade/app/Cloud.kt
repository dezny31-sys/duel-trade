package com.dueltrade.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class CloudSession(val accessToken: String, val userId: String)
data class CloudPlayer(val userId: String, val name: String, val startingBalance: Double)
data class CloudTrade(
    val userId: String,
    val symbol: String,
    val outcome: String,
    val amount: Double,
    val createdAt: String
) {
    val pnl: Double get() = if (outcome == "win") amount else -amount
}

object Cloud {
    const val BASE = "https://tkgnewlczzegdkyidroh.supabase.co"
    const val KEY = "sb_publishable_1J7fglLq_wRWdVkjqGoPwg_EB6GivXw"
    private const val KEY_ALIAS = "duel-trade-session-v1"
    private const val PREFS = "duel_cloud"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val webSocketClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generateKey()
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val packed = Base64.decode(value, Base64.NO_WRAP)
        require(packed.size > 12) { "Invalid encrypted session token." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        return String(cipher.doFinal(packed.copyOfRange(12, packed.size)), StandardCharsets.UTF_8)
    }

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        accessToken: String? = null
    ): String = withContext(Dispatchers.IO) {
        val connection = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("apikey", KEY)
            connection.setRequestProperty("Accept", "application/json")
            if (accessToken != null) {
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
            }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use {
                    it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
                }
            }
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                val detail = try {
                    JSONObject(response).optString("message").ifBlank {
                        JSONObject(response).optString("msg")
                    }
                } catch (_: Exception) {
                    ""
                }
                throw IllegalStateException(
                    if (detail.isBlank()) "Supabase request failed (HTTP $statusCode)." else detail
                )
            }
            response
        } finally {
            connection.disconnect()
        }
    }

    suspend fun auth(context: Context): CloudSession {
        val preferences = prefs(context)
        val encryptedRefreshToken = preferences.getString("refresh_encrypted", null)
        val legacyRefreshToken = preferences.getString("refresh", null)
        val refreshToken = when {
            encryptedRefreshToken != null -> decrypt(encryptedRefreshToken)
            !legacyRefreshToken.isNullOrBlank() -> legacyRefreshToken
            else -> null
        }
        val response = if (refreshToken == null) {
            try {
                request("POST", "/auth/v1/signup", JSONObject().put("data", JSONObject()))
            } catch (error: Exception) {
                val detail = error.message.orEmpty().lowercase()
                if ("anonymous" in detail || "disabled" in detail) {
                    throw IllegalStateException(
                        "Anonymous sign-in is unavailable. Enable anonymous sign-ins in Supabase Auth settings.",
                        error
                    )
                }
                throw error
            }
        } else {
            try {
                request(
                    "POST",
                    "/auth/v1/token?grant_type=refresh_token",
                    JSONObject().put("refresh_token", refreshToken)
                )
            } catch (error: Exception) {
                throw IllegalStateException(
                    "Could not restore your saved session. Check your connection; if the session expired, sign in again.",
                    error
                )
            }
        }
        val payload = JSONObject(response)
        val user = payload.optJSONObject("user")
            ?: throw IllegalStateException(
                "Supabase did not return a user. Enable anonymous sign-ins in Supabase Auth settings."
            )
        val newRefreshToken = payload.optString("refresh_token")
        if (newRefreshToken.isBlank()) {
            throw IllegalStateException("Supabase did not return a refresh token.")
        }
        preferences.edit()
            .putString("refresh_encrypted", encrypt(newRefreshToken))
            .remove("refresh")
            .putString("user", user.getString("id"))
            .apply()
        return CloudSession(payload.getString("access_token"), user.getString("id"))
    }

    fun room(context: Context) = prefs(context).getString("room", null)
    fun code(context: Context) = prefs(context).getString("code", null)
    fun name(context: Context) = prefs(context).getString("name", "PLAYER") ?: "PLAYER"
    fun balance(context: Context) = prefs(context).getFloat("balance", 20f)

    private fun save(context: Context, room: String, code: String, name: String, balance: Float) {
        prefs(context).edit()
            .putString("room", room)
            .putString("code", code)
            .putString("name", name)
            .putFloat("balance", balance)
            .apply()
    }

    fun leave(context: Context) {
        prefs(context).edit().remove("room").remove("code").apply()
    }

    suspend fun create(
        context: Context,
        session: CloudSession,
        name: String,
        startingBalance: Float
    ): Pair<String, String> {
        val result = JSONArray(
            request(
                "POST",
                "/rest/v1/rpc/create_duel_room",
                JSONObject()
                    .put("p_display_name", name)
                    .put("p_starting_balance", startingBalance),
                session.accessToken
            )
        ).getJSONObject(0)
        val roomId = result.getString("room_id")
        val inviteCode = result.getString("invite_code")
        save(context, roomId, inviteCode, name, startingBalance)
        return roomId to inviteCode
    }

    suspend fun join(
        context: Context,
        session: CloudSession,
        inviteCode: String,
        name: String,
        startingBalance: Float
    ): Pair<String, String> {
        val result = JSONArray(
            request(
                "POST",
                "/rest/v1/rpc/join_duel_room",
                JSONObject()
                    .put("p_invite_code", inviteCode)
                    .put("p_display_name", name)
                    .put("p_starting_balance", startingBalance),
                session.accessToken
            )
        ).getJSONObject(0)
        val roomId = result.getString("room_id")
        val returnedCode = result.getString("invite_code")
        save(context, roomId, returnedCode, name, startingBalance)
        return roomId to returnedCode
    }

    suspend fun players(roomId: String, session: CloudSession): List<CloudPlayer> {
        val result = JSONArray(
            request(
                "GET",
                "/rest/v1/duel_members?select=user_id,display_name,starting_balance&room_id=eq.$roomId",
                accessToken = session.accessToken
            )
        )
        return (0 until result.length()).map { index ->
            val player = result.getJSONObject(index)
            CloudPlayer(
                player.getString("user_id"),
                player.getString("display_name"),
                player.getDouble("starting_balance")
            )
        }
    }

    suspend fun trades(roomId: String, session: CloudSession): List<CloudTrade> {
        val result = JSONArray(
            request(
                "GET",
                "/rest/v1/duel_trades?select=user_id,symbol,outcome,amount,created_at&room_id=eq.$roomId&order=created_at.desc",
                accessToken = session.accessToken
            )
        )
        return (0 until result.length()).map { index ->
            val trade = result.getJSONObject(index)
            CloudTrade(
                trade.getString("user_id"),
                trade.getString("symbol"),
                trade.getString("outcome"),
                trade.getDouble("amount"),
                trade.getString("created_at")
            )
        }
    }

    suspend fun add(
        roomId: String,
        session: CloudSession,
        symbol: String,
        outcome: String,
        amount: Double
    ) {
        request(
            "POST",
            "/rest/v1/duel_trades",
            JSONObject()
                .put("room_id", roomId)
                .put("user_id", session.userId)
                .put("symbol", symbol)
                .put("outcome", outcome)
                .put("amount", amount),
            session.accessToken
        )
    }

    fun subscribe(
        roomId: String,
        session: CloudSession,
        onChange: () -> Unit,
        onConnectionChanged: (Boolean) -> Unit
    ): Closeable {
        return RoomSubscription(roomId, session, onChange, onConnectionChanged).also { it.connect() }
    }

    private class RoomSubscription(
        private val roomId: String,
        private val session: CloudSession,
        private val onChange: () -> Unit,
        private val onConnectionChanged: (Boolean) -> Unit
    ) : Closeable {
        private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
        private val seenEvents = LinkedHashSet<String>()
        @Volatile private var closed = false
        @Volatile private var socket: WebSocket? = null
        @Volatile private var retrySeconds = 1L
        @Volatile private var reconnectScheduled = false
        @Volatile private var heartbeat: java.util.concurrent.ScheduledFuture<*>? = null

        fun connect() {
            if (closed) return
            val key = URLEncoder.encode(KEY, StandardCharsets.UTF_8.name())
            val request = Request.Builder()
                .url("${BASE.replaceFirst("https://", "wss://")}/realtime/v1/websocket?apikey=$key&vsn=1.0.0")
                .build()
            socket = webSocketClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    retrySeconds = 1L
                    reconnectScheduled = false
                    val changes = JSONArray()
                        .put(
                            JSONObject()
                                .put("event", "*")
                                .put("schema", "public")
                                .put("table", "duel_members")
                                .put("filter", "room_id=eq.$roomId")
                        )
                        .put(
                            JSONObject()
                                .put("event", "INSERT")
                                .put("schema", "public")
                                .put("table", "duel_trades")
                                .put("filter", "room_id=eq.$roomId")
                        )
                    val config = JSONObject()
                        .put("broadcast", JSONObject().put("ack", false).put("self", false))
                        .put("presence", JSONObject().put("key", ""))
                        .put("postgres_changes", changes)
                    val join = JSONObject()
                        .put("topic", "realtime:duel-room:$roomId")
                        .put("event", "phx_join")
                        .put(
                            "payload",
                            JSONObject()
                                .put("config", config)
                                .put("access_token", session.accessToken)
                        )
                        .put("ref", "1")
                        .put("join_ref", "1")
                    webSocket.send(join.toString())
                    heartbeat?.cancel(false)
                    heartbeat = scheduler.scheduleAtFixedRate({
                        socket?.send(
                            JSONObject()
                                .put("topic", "phoenix")
                                .put("event", "heartbeat")
                                .put("payload", JSONObject())
                                .put("ref", System.nanoTime().toString())
                                .toString()
                        )
                    }, 25, 25, TimeUnit.SECONDS)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val message = try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        return
                    }
                    when (message.optString("event")) {
                        "phx_reply" -> {
                            val status = message.optJSONObject("payload")?.optString("status")
                            if (status == "ok") {
                                mainHandler.post { onConnectionChanged(true) }
                            } else if (status == "error") {
                                mainHandler.post { onConnectionChanged(false) }
                                scheduleReconnect()
                                webSocket.close(1011, "Realtime join failed")
                            }
                        }
                        "postgres_changes" -> {
                            val payload = message.optJSONObject("payload") ?: return
                            val eventKey = payload.optJSONObject("data")?.toString() ?: payload.toString()
                            synchronized(seenEvents) {
                                if (!seenEvents.add(eventKey)) return
                                if (seenEvents.size > 500) {
                                    val iterator = seenEvents.iterator()
                                    iterator.next()
                                    iterator.remove()
                                }
                            }
                            mainHandler.post(onChange)
                        }
                        "phx_error", "phx_close" -> {
                            mainHandler.post { onConnectionChanged(false) }
                            scheduleReconnect()
                            webSocket.close(1011, "Realtime channel failed")
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    mainHandler.post { onConnectionChanged(false) }
                    scheduleReconnect()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    mainHandler.post { onConnectionChanged(false) }
                    scheduleReconnect()
                }
            })
        }

        private fun scheduleReconnect() {
            heartbeat?.cancel(false)
            if (closed || reconnectScheduled) return
            reconnectScheduled = true
            val delay = retrySeconds
            retrySeconds = (retrySeconds * 2).coerceAtMost(30)
            scheduler.schedule({
                reconnectScheduled = false
                connect()
            }, delay, TimeUnit.SECONDS)
        }

        override fun close() {
            closed = true
            heartbeat?.cancel(true)
            socket?.close(1000, "Room screen closed")
            scheduler.shutdownNow()
        }
    }
}
