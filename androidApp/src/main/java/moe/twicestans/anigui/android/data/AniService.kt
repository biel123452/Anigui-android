package moe.twicestans.anigui.android.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

internal const val CLOUD = "https://nuvem.twicestans.moe"
private const val AUTH = "https://auth.twicestans.moe"
private const val AUTH_HOST = "auth.twicestans.moe"
// Fallback IPv4 verified from independent public DNS resolvers; TLS still verifies AUTH_HOST.
private val AUTH_FALLBACK_IPV4 = byteArrayOf(65, 21, 93, -28)
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                try {
                    return Dns.SYSTEM.lookup(hostname)
                } catch (error: UnknownHostException) {
                    if (!hostname.equals(AUTH_HOST, ignoreCase = true)) throw error
                    return listOf(InetAddress.getByAddress(hostname, AUTH_FALLBACK_IPV4))
                }
            }
        })
        .build()
}
private const val ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJyb2xlIjoiYW5vbiIsImlzcyI6InN1cGFiYXNlIiwiaWF0IjoxNzkxNzMwNDI5LCJleHAiOjE5NDk0MTA0Mjl9.vVKdnGvA4q4lZyZlLzQeO7qjc3J8kUlfnEke495fgjU"
private const val REDIRECT = "http://localhost:3000/auth/callback"
private val PLAYABLE_EXTENSIONS = setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")

data class AniFile(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: String,
    val extension: String?
) {
    val isPlayable: Boolean
        get() = (extension ?: name.substringAfterLast('.', "")).removePrefix(".").lowercase() in PLAYABLE_EXTENSIONS
}

data class DirectoryListing(val path: String, val parent: String?, val files: List<AniFile>)
data class SearchHit(val name: String, val path: String, val kind: String)
data class AniSession(val raw: String, val accessToken: String, val refreshToken: String, val expiresAt: Long)

class AniService(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("anigui_private", Context.MODE_PRIVATE)
    private var current: AniSession? = null

    init { current = readSavedSession() }

    fun savedSession(): AniSession? = current

    suspend fun login(saveOnDevice: Boolean = true, openBrowser: suspend (String) -> Unit): AniSession {
        val fresh = withContext(Dispatchers.IO) {
            val server = try {
                ServerSocket(3000, 4).apply { soTimeout = 1000 }
            } catch (e: Exception) {
                throw IOException("Não foi possível iniciar o retorno de login na porta 3000. Feche outra tentativa e tente de novo.", e)
            }
            val verifierBytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            val verifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val challenge = Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.UTF_8)),
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
            val authUrl = Uri.parse("$AUTH/auth/v1/authorize").buildUpon()
                .appendQueryParameter("provider", "discord")
                .appendQueryParameter("redirect_to", REDIRECT)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "s256")
                .build().toString()
            Triple(server, verifier, authUrl)
        }

        try {
            openBrowser(fresh.third)
            val code = withContext(Dispatchers.IO) { awaitCallback(fresh.first) }
            val session = withContext(Dispatchers.IO) { exchangeCode(code, fresh.second) }
            if (saveOnDevice) saveSession(session)
            return session
        } finally {
            runCatching { fresh.first.close() }
        }
    }

    suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val session = validSession()
        val url = "$CLOUD/api/files?path=${encode(path)}"
        val json = getJson(url, cookie(session))
        val files = json.optJSONArray("files") ?: JSONArray()
        DirectoryListing(
            path = json.optString("path", path),
            parent = json.optString("parent").takeUnless { it.isBlank() || it == "null" },
            files = (0 until files.length()).mapNotNull { i ->
                files.optJSONObject(i)?.let { item ->
                    AniFile(
                        name = item.optString("name"),
                        isDirectory = item.optBoolean("is_directory"),
                        size = item.optLong("size", 0L),
                        modified = item.optString("modified"),
                        extension = item.optString("extension").takeUnless { it.isBlank() || it == "null" }
                    )
                }
            }
        )
    }

    suspend fun search(query: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val session = validSession()
        val json = getJson("$CLOUD/api/search?q=${encode(query)}", cookie(session))
        val results = json.optJSONArray("results") ?: JSONArray()
        (0 until results.length()).mapNotNull { i ->
            results.optJSONObject(i)?.let {
                SearchHit(it.optString("name"), it.optString("path"), it.optString("kind"))
            }
        }
    }

    suspend fun sessionCookie(): String = withContext(Dispatchers.IO) { cookie(validSession()) }

    fun streamUrl(remotePath: String): String = "$CLOUD/api/download?path=${encode(remotePath)}"

    fun signOut() {
        current = null
        prefs.edit().remove("session_gcm").apply()
    }

    internal fun importSession(raw: String) = saveSession(parseSession(JSONObject(raw)))

    @Synchronized private fun validSession(): AniSession {
        var session = current ?: throw IOException("Entre com sua conta para abrir o acervo.")
        if (session.expiresAt <= System.currentTimeMillis() / 1000L + 120L) {
            val response = authToken(
                "refresh_token",
                JSONObject().put("refresh_token", session.refreshToken)
            )
            val merged = JSONObject(session.raw)
            val keys = response.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!response.isNull(key)) merged.put(key, response.get(key))
            }
            merged.put(
                "expires_at",
                response.optLong("expires_at", System.currentTimeMillis() / 1000L + response.optLong("expires_in", 3600L))
            )
            session = parseSession(merged)
            saveSession(session)
        }
        return session
    }

    private fun exchangeCode(code: String, verifier: String): AniSession {
        val result = authToken(
            "pkce",
            JSONObject().put("auth_code", code).put("code_verifier", verifier)
        )
        if (!result.has("expires_at")) {
            result.put("expires_at", System.currentTimeMillis() / 1000L + result.optLong("expires_in", 3600L))
        }
        return parseSession(result)
    }

    private fun parseSession(json: JSONObject): AniSession {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) throw IOException("A resposta de login não trouxe os tokens esperados.")
        return AniSession(json.toString(), access, refresh, json.optLong("expires_at", 0L))
    }

    private fun cookie(session: AniSession): String {
        val encoded = "base64-" + Base64.encodeToString(session.raw.toByteArray(StandardCharsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return encoded.chunked(3000).mapIndexed { index, chunk ->
            "sb-auth-auth-token.$index=$chunk"
        }.joinToString("; ")
    }

    private fun awaitCallback(server: ServerSocket): String {
        val deadline = System.currentTimeMillis() + 180_000L
        while (System.currentTimeMillis() < deadline) {
            try {
                server.accept().use { socket ->
                    if (!socket.inetAddress.isLoopbackAddress) return@use
                    socket.soTimeout = 2000
                    val request = socket.getInputStream().bufferedReader(StandardCharsets.US_ASCII).readLine().orEmpty()
                    val target = request.split(' ').getOrNull(1).orEmpty()
                    if (!target.startsWith("/auth/callback")) {
                        respond(socket, "400 Bad Request", "Retorno de autenticação inválido.")
                        return@use
                    }
                    val callback = Uri.parse("http://127.0.0.1$target")
                    val denied = callback.getQueryParameter("error_description") ?: callback.getQueryParameter("error")
                    val code = callback.getQueryParameter("code")
                    if (!denied.isNullOrBlank()) {
                        respond(socket, "200 OK", "Login cancelado. Volte ao LumeTela.")
                        throw IOException("Autorização recusada: $denied")
                    }
                    if (!code.isNullOrBlank()) {
                        respond(socket, "200 OK", "Código recebido. Volte ao LumeTela para concluir o login.", openApp = true)
                        return code
                    }
                    respond(socket, "400 Bad Request", "O retorno não continha um código de autorização.")
                }
            } catch (_: SocketTimeoutException) {
                // Polling do socket permite um timeout total e cancelamento previsível.
            }
        }
        throw IOException("O login expirou. Tente novamente.")
    }

    private fun respond(socket: java.net.Socket, status: String, message: String, openApp: Boolean = false) {
        val safeMessage = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
        val returnAction = if (openApp) "<p><a style='color:#b9a0ff' href='lumetela://auth-return'>Abrir LumeTela</a></p><script>setTimeout(function(){location.href='lumetela://auth-return'},350)</script>" else ""
        val body = "<!doctype html><html lang=pt-BR><meta charset=utf-8><meta name=viewport content='width=device-width'><title>LumeTela</title><body style='font:16px sans-serif;background:#111;color:#eee;padding:24px'>$safeMessage$returnAction</body></html>"
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        socket.getOutputStream().write(
            ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII)
        )
        socket.getOutputStream().write(bytes)
        socket.getOutputStream().flush()
    }

    private fun getJson(url: String, cookie: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumeTela-Android/1.0")
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .get()
            .build()
        return try {
            httpClient.newCall(request).execute().use { readResponse(it) }
        } catch (e: UnknownHostException) {
            throw dnsFailure(url, e)
        }
    }

    private fun authToken(grantType: String, json: JSONObject): JSONObject {
        val request = Request.Builder()
            .url("$AUTH/auth/v1/token?grant_type=$grantType")
            .header("Accept", "application/json")
            .header("apikey", ANON_KEY)
            .header("Authorization", "Bearer $ANON_KEY")
        val payload = json.toString().toRequestBody(JSON_MEDIA_TYPE)
        val tokenRequest = request.post(object : RequestBody() {
            override fun contentType() = payload.contentType()
            override fun contentLength() = payload.contentLength()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) = payload.writeTo(sink)
        }).build()
        return connectAcervoAuth {
            httpClient.newCall(tokenRequest).execute().use { response ->
                if (response.code in setOf(400, 401, 403)) {
                    throw IOException(if (grantType == "refresh_token") {
                        "Sua sessão do Acervo não pôde ser renovada. Em Mais → Ajustes, saia da conta e entre novamente pelo Discord."
                    } else {
                        "O servidor do Acervo recusou o login. Inicie uma nova autorização pelo Discord."
                    })
                }
                if (response.code in 500..599) {
                    throw IOException("O serviço de login do Acervo está indisponível. Tente novamente mais tarde.")
                }
                readResponse(response)
            }
        }
    }

    private fun readResponse(response: Response): JSONObject {
        val status = response.code
        val body = response.body?.string().orEmpty()
        if (status !in 200..299) {
            val detail = runCatching {
                val error = JSONObject(body)
                error.optString("detail").ifBlank { error.optString("error_description") }.ifBlank { error.optString("msg") }
            }.getOrDefault("")
            throw IOException(if (detail.isNotBlank()) detail else "Falha de rede (HTTP $status).")
        }
        return try { JSONObject(body) } catch (e: Exception) { throw IOException("Resposta inválida do serviço.", e) }
    }

    private fun dnsFailure(url: String, cause: UnknownHostException): IOException {
        val host = runCatching { URL(url).host }.getOrDefault("servidor")
        return IOException("O Android não conseguiu localizar $host. Teste outra rede e confira DNS privado, VPN ou bloqueador DNS; depois toque em Entrar novamente.", cause)
    }

    private fun saveSession(session: AniSession) {
        current = session
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(session.raw.toByteArray(StandardCharsets.UTF_8))
        val payload = cipher.iv + encrypted
        prefs.edit().putString("session_gcm", Base64.encodeToString(payload, Base64.NO_WRAP)).apply()
    }

    private fun readSavedSession(): AniSession? = runCatching {
        val payload = Base64.decode(prefs.getString("session_gcm", null), Base64.NO_WRAP)
        val iv = payload.copyOfRange(0, 12)
        val ciphertext = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        parseSession(JSONObject(String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)))
    }.getOrNull()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("anigui_session_key", null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder("anigui_session_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
