package app.frank.vpn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

internal object Core {
    init { System.loadLibrary("frank") }
    external fun parse(yaml: ByteArray): ByteArray?
    external fun probe(home: ByteArray, nodes: ByteArray): ByteArray?
    external fun start(home: ByteArray, node: ByteArray, fd: Int): Boolean
    external fun verify(): Boolean
    external fun interrupt()
    external fun stop()
}

private fun stableId(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.encodeToByteArray()).take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal class Node(val name: String, val protocol: String, val data: String) {
    val id = stableId("$name\u0000$protocol\u0000$data")
}

internal class Profile(val url: String, val nodes: List<Node>, val selected: Int) {
    val current get() = nodes[selected]
    val fingerprint = stableId(nodes.map { it.id }.sorted().joinToString("\u0000"))
}

internal class ImportFailure(val reason: String) : Exception()

internal class Subscription(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "profile.bin"))
    private val alias = "frank.subscription.v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return generator.generateKey()
    }

    private fun read(): JSONObject {
        val bytes = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        return JSONObject(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
    }

    private fun write(record: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(record.toString().encodeToByteArray())
        val output = file.startWrite()
        try {
            output.write(cipher.iv)
            output.write(ciphertext)
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
    }

    private fun decode(record: JSONObject): Profile {
        val array = record.getJSONArray("nodes")
        val nodes = List(array.length()) { i ->
            val item = array.getJSONObject(i)
            Node(item.getString("name"), item.getString("protocol"), item.getString("data"))
        }
        val selected = record.getInt("selected")
        check(selected in nodes.indices)
        return Profile(record.optString("url"), nodes, selected)
    }

    fun loadOrNull(): Profile? = runCatching { if (file.baseFile.exists()) decode(read()) else null }.getOrNull()

    fun select(index: Int) {
        val record = read()
        check(index in 0 until record.getJSONArray("nodes").length())
        write(record.put("selected", index))
    }

    fun importProfile(link: String): Profile {
        val yaml = try {
            fetch(link)
        } catch (_: IOException) {
            throw ImportFailure("无法下载订阅，请检查网络和链接后重试。")
        }
        val payload = Core.parse(yaml) ?: throw ImportFailure("未找到可用节点。请在 Kitty 后台复制 Clash 订阅链接，而不是通用订阅。")
        val record = JSONObject().put("url", link).put("nodes", JSONArray(payload.decodeToString())).put("selected", 0)
        val profile = decode(record)
        write(record)
        return profile
    }

    private fun fetch(link: String): ByteArray {
        var uri = runCatching { URI(link.trim()) }.getOrNull() ?: throw ImportFailure("请输入完整的 HTTPS 链接。")
        repeat(5) {
            if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.userInfo != null) {
                throw ImportFailure("仅支持 HTTPS 订阅链接。")
            }
            val request = uri.toURL().openConnection() as HttpsURLConnection
            try {
                request.useCaches = false
                request.instanceFollowRedirects = false
                request.connectTimeout = 10000
                request.readTimeout = 15000
                request.setRequestProperty("User-Agent", "clash.meta/1.19.15")
                when (request.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        uri = uri.resolve(request.getHeaderField("Location") ?: throw IOException())
                        return@repeat
                    }
                    200 -> Unit
                    else -> throw ImportFailure("订阅服务返回 ${request.responseCode}，请确认链接有效。")
                }
                return request.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    val out = ByteArrayOutputStream()
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > 2 * 1024 * 1024) throw ImportFailure("订阅内容超过 2 MB。")
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
            } finally {
                request.disconnect()
            }
        }
        throw ImportFailure("订阅重定向次数过多。")
    }
}
