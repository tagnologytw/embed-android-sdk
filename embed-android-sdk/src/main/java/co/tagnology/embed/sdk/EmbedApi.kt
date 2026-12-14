package co.tagnology.embed.sdk

import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The server says this merchant has not been granted App SDK access
 * (HTTP 403 with errorCode APP_SDK_DISABLED). The App should not show widgets.
 */
internal class AppSdkDisabledException :
    IllegalStateException("App SDK 未開通（errorCode=${EmbedAndroidSDK.ERROR_CODE_APP_SDK_DISABLED}）")

/** What /widget/embedMedia says about a folder the App placed with EmbedWidgetView(folderId = ...). */
internal data class EmbedFolderLookup(
    val outcome: Outcome,
    val folderName: String? = null,
    val layout: String? = null,
) {
    enum class Outcome {
        /** The folder exists and has media to show. */
        AVAILABLE,
        /** The folder exists but has no media (or none is visible now). */
        NO_MEDIA,
        /** The folder does not exist, or its merchant's subscription expired (HTTP 404). */
        NOT_FOUND,
    }
}

internal object EmbedApi {
    private const val TAG = "EmbedSDK"
    private val FOLDER_ID_PATTERN = Regex("^[A-Za-z0-9_-]{1,40}$")

    /** folderIds the web script accepts for embed containers. */
    fun isValidFolderId(folderId: String): Boolean = FOLDER_ID_PATTERN.matches(folderId)

    /**
     * Calls GET /widget/embedMedia (the same cacheable request the /display page makes) to check
     * a folder placed with EmbedWidgetView(folderId = ...). limit=1 is enough to know there is media.
     */
    fun fetchFolderLookup(baseUrl: String, folderId: String, timeoutMs: Int = 10_000): Result<EmbedFolderLookup> {
        return runCatching {
            require(isValidFolderId(folderId)) { "folderId 格式錯誤" }
            val endpoint = "${baseUrl.trimEnd('/')}/widget/embedMedia?folderId=$folderId&limit=1"
            Log.d(TAG, "fetchFolderLookup endpoint=$endpoint")
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
            }
            try {
                val statusCode = connection.responseCode
                val body = if (statusCode in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    null
                }
                parseFolderLookup(statusCode, body)
            } finally {
                connection.disconnect()
            }
        }
    }

    internal fun parseFolderLookup(statusCode: Int, body: String?): EmbedFolderLookup {
        if (statusCode == 404) return EmbedFolderLookup(EmbedFolderLookup.Outcome.NOT_FOUND)
        check(statusCode in 200..299 && body != null) { "embedMedia API error status=$statusCode" }
        val root = JSONObject(body)
        val hasMedia = (root.optJSONArray("mediaList")?.length() ?: 0) > 0
        return EmbedFolderLookup(
            outcome = if (hasMedia) EmbedFolderLookup.Outcome.AVAILABLE else EmbedFolderLookup.Outcome.NO_MEDIA,
            folderName = root.optString("folderName").ifBlank { null },
            layout = root.optJSONObject("setting")?.optString("layout")?.ifBlank { null },
        )
    }
    fun fetchPageBundle(
        baseUrl: String,
        pageUrl: String,
        pageId: String,
        mid: String,
        payloadSecret: String,
        timeoutMs: Long = 0,
    ): Result<List<EmbedWidgetItem>> {
        return runCatching {
            val endpoint = "${baseUrl.trimEnd('/')}/widget/pageBundle"
            Log.d(TAG, "fetchPageBundle endpoint=$endpoint pageUrl=$pageUrl pageId=$pageId mid=$mid")
            // A request past initialize's deadline is dropped, so stop it there too.
            val socketTimeoutMs = if (timeoutMs > 0) timeoutMs.coerceAtMost(10_000L).toInt() else 10_000
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = socketTimeoutMs
                readTimeout = socketTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            val request = buildEncryptedRequest(
                pageUrl = pageUrl,
                pageId = pageId,
                mid = mid,
                payloadSecret = payloadSecret,
            )

            BufferedOutputStream(connection.outputStream).use { out ->
                out.write(request.toString().toByteArray())
                out.flush()
            }

            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                if (statusCode == 403 && readErrorCode(connection) == EmbedAndroidSDK.ERROR_CODE_APP_SDK_DISABLED) {
                    throw AppSdkDisabledException()
                }
                throw IllegalStateException("pageBundle API error status=$statusCode")
            }

            val bodyText = connection.inputStream.bufferedReader().use { it.readText() }
            Log.d(TAG, "fetchPageBundle success status=$statusCode bodyLength=${bodyText.length}")
            parsePageBundle(bodyText, pageUrl)
        }
    }

    /** Reads "errorCode" from an error response body; null when missing or not JSON. */
    private fun readErrorCode(connection: HttpURLConnection): String? = runCatching {
        val text = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: return@runCatching null
        JSONObject(text).optString("errorCode").ifBlank { null }
    }.getOrNull()

    private fun parsePageBundle(bodyText: String, pageUrl: String): List<EmbedWidgetItem> {
        val root = JSONObject(bodyText)
        val pageBundle = root.optJSONArray("pageBundle") ?: JSONArray()
        if (pageBundle.length() == 0) return emptyList()

        val widgets = mutableListOf<EmbedWidgetItem>()
        for (i in 0 until pageBundle.length()) {
            val item = pageBundle.optJSONObject(i) ?: continue
            val folderId = item.optString("folderId")
            val folderName = item.optString("folderName", "內容牆")
            val embedLocation = item.optString("embedLocation")
            val clickUrl = item.optString("productUrl", pageUrl)
            val mediaId = item.optString("mediaId").ifBlank { null }
            val layout = item.optString("layout").ifBlank { null }

            if (folderId.isBlank()) continue

            val isFloatingMedia = layout.equals("floatingmedia", ignoreCase = true)
            // FloatingMedia carries its position in "floatingMediaPosition" (top-level,
            // falling back to setting.floatingMediaPosition), not in embedLocation.
            val floatingMediaPosition = if (isFloatingMedia) {
                item.optString("floatingMediaPosition").ifBlank { null }
                    ?: item.optJSONObject("setting")?.optString("floatingMediaPosition")?.ifBlank { null }
            } else {
                null
            }

            val position = if (isFloatingMedia) {
                embedPositionForFloatingMediaPosition(floatingMediaPosition) ?: run {
                    Log.w(
                        TAG,
                        "pageBundle skip floatingMedia index=$i folderId=$folderId unknown floatingMediaPosition=$floatingMediaPosition"
                    )
                    null
                } ?: continue
            } else {
                // CUSTOMIZED folders are placed by the App with EmbedWidgetView(folderId = ...), not by position.
                runCatching { EmbedPosition.valueOf(embedLocation) }.getOrNull()
                    ?.takeIf { it != EmbedPosition.CUSTOMIZED } ?: continue
            }

            Log.d(
                TAG,
                "pageBundle item index=$i folderId=$folderId layout=${layout ?: "null"} embedLocation=$embedLocation floatingMediaPosition=${floatingMediaPosition ?: "null"} folderName=$folderName"
            )

            widgets += EmbedWidgetItem(
                folderId = folderId,
                folderName = folderName,
                position = position,
                html = null,
                layout = layout,
                clickUrl = clickUrl,
                mediaId = mediaId,
                floatingMediaPosition = floatingMediaPosition,
                embedLocation = embedLocation.ifBlank { null },
            )
        }

        Log.d(TAG, "pageBundle parsed widgets=${widgets.size}")

        return widgets
    }

    private fun buildEncryptedRequest(
        pageUrl: String,
        pageId: String,
        mid: String,
        payloadSecret: String,
    ): JSONObject {
        val midInt = mid.toIntOrNull() ?: throw IllegalArgumentException("mid must be numeric")
        val secretDecoded = try {
            Base64.decode(payloadSecret, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw IllegalArgumentException("payloadSecret must be base64")
        require(secretDecoded.size == 32) { "payloadSecret must decode to 32 bytes" }

        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest((mid + payloadSecret).toByteArray(Charsets.UTF_8))
        val keySpec = SecretKeySpec(keyBytes, "AES")

        val iv = ByteArray(12)
        SecureRandom().nextBytes(iv)

        val payload = JSONObject()
            .put("mid", midInt)
            .put("id", pageId)
            .put("url", pageUrl)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(payload)

        val tagLength = 16
        val ciphertext = encrypted.copyOfRange(0, encrypted.size - tagLength)
        val tag = encrypted.copyOfRange(encrypted.size - tagLength, encrypted.size)

        return JSONObject()
            .put("mid", midInt)
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("payload", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .put("tag", Base64.encodeToString(tag, Base64.NO_WRAP))
    }
}
