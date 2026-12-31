package app.gymlog.system

import app.gymlog.BuildConfig
import app.gymlog.data.MAX_LOOK_BODY_BYTES
import app.gymlog.data.AppJson
import app.gymlog.data.isLookId
import java.io.IOException
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonPrimitive

class CoachError(val why: String, val status: Int = 0) : IOException(why)

internal class CoachPinMismatch : CertificateException()

/** 握手失败时，系统可能把证书检查的原因包好几层。 */
internal fun coachConnectionMessage(error: IOException): String =
    if (generateSequence<Throwable>(error) { it.cause }.any { it is CoachPinMismatch }) "证书没对上，请核对自己机器的证书指纹。"
    else "连不上自己的机器。看看机器是否开着，网络通了再试。"

/** 只给这台机器的连接装证书检查，系统和其他连接的信任设置不动。 */
class Coach private constructor(private val base: URL, private val token: String, private val pin: ByteArray) {
    private fun matches(cert: X509Certificate) =
        MessageDigest.isEqual(pin, MessageDigest.getInstance("SHA-256").digest(cert.encoded))

    private val sockets = SSLContext.getInstance("TLS").apply {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) { throw CertificateException() }
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw CertificateException()
                if (!matches(leaf)) throw CoachPinMismatch()
                leaf.checkValidity()
            }
        }
        init(null, arrayOf<TrustManager>(trust), null)
    }.socketFactory

    fun post(body: JsonObject): JsonObject {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_LOOK_BODY_BYTES) throw CoachError("这次的内容超过 8 MB，请缩短说明或选段再发。", 413)
        val ping = request("GET", "/v1/ping", 200)
        if ((ping["ok"] as? JsonPrimitive)?.booleanOrNull != true || (ping["version"] as? JsonPrimitive)?.intOrNull != 1)
            throw CoachError("自己的机器还没准备好，请核对服务版本后再发。")
        return request("POST", "/v1/looks", 202, bytes)
    }
    fun poll(id: String): JsonObject {
        require(isLookId(id))
        return request("GET", "/v1/looks/$id", 200)
    }
    fun delete(id: String) {
        require(isLookId(id))
        request("DELETE", "/v1/looks/$id", 204)
    }

    private fun request(method: String, path: String, expected: Int, bytes: ByteArray? = null): JsonObject {
        val connection = URL(base, path).openConnection() as HttpsURLConnection
        try {
            connection.sslSocketFactory = sockets
            // 自签证书可能没有写 IP。地址必须是配置的主机，叶子证书必须逐字节对应配置的指纹。
            connection.hostnameVerifier = javax.net.ssl.HostnameVerifier { host, session ->
                host.equals(base.host, ignoreCase = true) && (session.peerCertificates.firstOrNull() as? X509Certificate)?.let(::matches) == true
            }
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (bytes != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (expected == 204 && code in listOf(204, 404)) return JsonObject(emptyMap())
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val json = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buffer = CharArray(128 * 1024)
                var n = 0
                while (n < buffer.size) {
                    val got = reader.read(buffer, n, buffer.size - n)
                    if (got < 0) break
                    n += got
                }
                if (n == buffer.size) null else runCatching { AppJson.parseToJsonElement(String(buffer, 0, n)) as? JsonObject }.getOrNull()
            }
            if (code != expected) {
                val reason = (json?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.take(500)
                val fallback = when (code) {
                    401, 403 -> "机器没认出令牌，请核对配置后再试。"
                    404 -> "机器上已经找不到这次分析了，请重新选一段。"
                    413 -> "这段画面太大了，换一段短一点的视频试试。"
                    429 -> "现在排满了，请稍后再发一次。"
                    else -> "机器这次没能处理，请稍后再试。"
                }
                throw CoachError(if (code in 400..499) reason?.ifBlank { null } ?: fallback else fallback, code)
            }
            return json ?: throw CoachError("机器的答复没读完整，请稍后再试。")
        } catch (e: CoachError) {
            throw e
        } catch (e: IOException) {
            throw CoachError(coachConnectionMessage(e))
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        val configured by lazy { from(BuildConfig.COACH, BuildConfig.COACH_TOKEN, BuildConfig.COACH_CERT) }

        fun from(address: String, token: String, fingerprint: String): Coach? {
            val uri = runCatching { URI(address) }.getOrNull() ?: return null
            val hex = fingerprint.trim().replace(":", "")
            if (!uri.scheme.equals("https", true) || uri.host.isNullOrEmpty() || uri.userInfo != null || uri.rawPath.orEmpty() !in listOf("", "/")
                || uri.rawQuery != null || uri.rawFragment != null || uri.port !in -1..65535 || uri.port == 0
                || token.isBlank() || token.any { it.code !in 33..126 } || !hex.matches(Regex("[0-9a-fA-F]{64}"))) return null
            return Coach(uri.toURL(), token, hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        }
    }
}
