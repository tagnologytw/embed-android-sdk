package co.tagnology.embed.sdk

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketTimeoutException
import java.net.URL

object EmbedAndroidSDK {
    private const val DEFAULT_BASE_URL = "https://embed.tagnology.co/api"
    private const val TAG = "EmbedSDK"

    /**
     * Default limit for initialize to get the page data. Past it, initialize returns
     * a 408 error and the App should not show the widgets.
     */
    const val DEFAULT_INITIALIZE_TIMEOUT_MS = 3_000L

    /**
     * errorCode the server returns (HTTP 403) when the merchant has not been granted
     * App SDK access in the Tagnology admin. initialize then returns an error with
     * statusCode 403 and this errorCode: hide every widget and do not retry.
     */
    const val ERROR_CODE_APP_SDK_DISABLED = "APP_SDK_DISABLED"

    // pageBundle requests run here so initialize can stop waiting at the deadline:
    // a blocking HttpURLConnection does not respond to coroutine cancellation.
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val BELOW_BUY_BUTTON = EmbedPosition.BELOW_BUY_BUTTON
    val BELOW_MAIN_PRODUCT_INFO = EmbedPosition.BELOW_MAIN_PRODUCT_INFO
    val ABOVE_RECOMMENDATION = EmbedPosition.ABOVE_RECOMMENDATION
    val ABOVE_FILTER = EmbedPosition.ABOVE_FILTER

    // 浮窗影音固定版位
    val FIXED_BOTTOM_LEFT = EmbedPosition.FIXED_BOTTOM_LEFT
    val FIXED_BOTTOM_RIGHT = EmbedPosition.FIXED_BOTTOM_RIGHT
    val FIXED_TOP_LEFT = EmbedPosition.FIXED_TOP_LEFT
    val FIXED_TOP_RIGHT = EmbedPosition.FIXED_TOP_RIGHT
    val FIXED_CENTER_LEFT = EmbedPosition.FIXED_CENTER_LEFT
    val FIXED_CENTER_RIGHT = EmbedPosition.FIXED_CENTER_RIGHT

    /**
     * Lets the App open links tapped in widgets and the lightbox (for example product cards)
     * itself, such as a native product page instead of the browser. The handler gets every
     * link that leaves embed.tagnology.co, on the main thread.
     * - Return true: the App opened the link. The SDK does not open the browser, and closes
     *   the lightbox if it is showing.
     * - Return false: the SDK opens the link as before (browser or an app that claims it).
     * Not set (default) or null: every link opens as before.
     */
    @JvmStatic
    fun setLinkHandler(handler: EmbedLinkHandler?) {
        EmbedLinkOpener.appHandler = handler?.let { EmbedLinkClickHandler { click -> it.shouldOverrideUrl(click.url) } }
    }

    /**
     * Same as [setLinkHandler], but the handler gets an [EmbedLinkClick]: the tapped link
     * ([EmbedLinkClick.url]), the link with the full embed UTM composed by the SDK
     * ([EmbedLinkClick.trackingUrl]), and the widget it was tapped in (folderId, folderName,
     * position, mediaId, pageUrl). Return values work the same as [setLinkHandler].
     * setLinkHandler and setLinkClickHandler share one slot; the last call wins.
     */
    @JvmStatic
    fun setLinkClickHandler(handler: EmbedLinkClickHandler?) {
        EmbedLinkOpener.appHandler = handler
    }

    private val lock = Mutex()
    private val pageBundleCache = mutableMapOf<String, List<EmbedWidgetItem>>()
    private val mockPageBundle = mutableMapOf<String, List<EmbedWidgetItem>>()
    private val baseUrlByPage = mutableMapOf<String, String>()

    /**
     * Folder lookups for EmbedWidgetView(folderId = ...), shared by views of the same folder.
     * Cleared whenever initialize requests a page again, so forceRefresh also refreshes folders.
     */
    private val folderLookupCache = mutableMapOf<String, EmbedFolderLookup>()

    /**
     * Folders shown with EmbedWidgetView(folderId = ...) per page URL. A later initialize of the
     * same page (e.g. forceRefresh on return) adds them back to analytics before the views reload.
     */
    private val placedFolders = mutableMapOf<String, List<EmbedWidgetItem>>()

    /** Time limit for one folder lookup of EmbedWidgetView(folderId = ...). */
    internal const val FOLDER_LOOKUP_TIMEOUT_MS = 10_000L

    /**
     * Initializes embed data for the current page. Call it before showing EmbedWidgetView.
     *
     * @param timeoutMs Milliseconds allowed to get the page data (DEFAULT_INITIALIZE_TIMEOUT_MS, 3000).
     *        Past it, initialize returns a 408 error. 0 or less means no limit.
     * @return null on success; the error when initialization fails.
     */
    suspend fun initialize(
        pageUrl: String,
        mid: String,
        secret: String,
        baseUrl: String = DEFAULT_BASE_URL,
        forceRefresh: Boolean = false,
        timeoutMs: Long = DEFAULT_INITIALIZE_TIMEOUT_MS,
    ): EmbedWidgetLoadError? = withContext(Dispatchers.IO) {
        Log.d(TAG, "initialize start pageUrl=$pageUrl mid=$mid forceRefresh=$forceRefresh timeoutMs=$timeoutMs")
        val pageId = extractPageId(pageUrl) ?: return@withContext EmbedWidgetLoadError(
            statusCode = 422,
            message = "pageUrl 無法解析頁面 ID",
            pageUrl = pageUrl,
            position = EmbedPosition.BELOW_BUY_BUTTON,
        ).also { Log.e(TAG, "initialize fail status=422 reason=invalid pageUrl") }

        if (!isSecretValid(secret)) {
            return@withContext EmbedWidgetLoadError(
                statusCode = 422,
                message = "secret 格式錯誤，必須為 Base64 且 decode 後 32 bytes",
                pageUrl = pageUrl,
                position = EmbedPosition.BELOW_BUY_BUTTON,
            ).also { Log.e(TAG, "initialize fail status=422 reason=invalid secret") }
        }

        lock.withLock {
            if (!forceRefresh && pageBundleCache.containsKey(pageUrl)) {
                Log.d(TAG, "initialize skip hit cache pageUrl=$pageUrl")
                val cachedWidgets = pageBundleCache[pageUrl].orEmpty()
                EmbedAnalyticsTracker.beginPageIfNeeded(
                    pageUrl = pageUrl,
                    widgets = cachedWidgets,
                    baseUrl = baseUrl,
                    forceNewSession = forceRefresh,
                )
                placedFolders[pageUrl]?.let { EmbedAnalyticsTracker.addFolders(it, pageUrl = pageUrl, baseUrl = baseUrl) }
                return@withContext null
            }
        }

        // A new request for the page: folders are looked up again too.
        lock.withLock {
            folderLookupCache.clear()
            baseUrlByPage[pageUrl] = baseUrl
        }

        mockPageBundle[pageUrl]?.let { mocked ->
            lock.withLock { pageBundleCache[pageUrl] = mocked }
            Log.d(TAG, "initialize use mock pageBundle size=${mocked.size} pageUrl=$pageUrl")
            EmbedAnalyticsTracker.beginPageIfNeeded(
                pageUrl = pageUrl,
                widgets = mocked,
                baseUrl = baseUrl,
                forceNewSession = forceRefresh,
            )
            lock.withLock { placedFolders[pageUrl] }?.let { EmbedAnalyticsTracker.addFolders(it, pageUrl = pageUrl, baseUrl = baseUrl) }
            return@withContext null
        }

        val result = withDeadline(timeoutMs) {
            EmbedApi.fetchPageBundle(
                baseUrl = baseUrl,
                pageUrl = pageUrl,
                pageId = pageId,
                mid = mid,
                payloadSecret = secret,
                timeoutMs = timeoutMs,
            )
        } ?: return@withContext EmbedWidgetLoadError(
            statusCode = 408,
            message = "pageBundle 超過 ${timeoutMs}ms 未回應",
            pageUrl = pageUrl,
            position = EmbedPosition.BELOW_BUY_BUTTON,
        ).also { Log.e(TAG, "initialize fail status=408 timeoutMs=$timeoutMs pageUrl=$pageUrl") }

        return@withContext if (result.isSuccess) {
            val widgets = result.getOrDefault(emptyList())
            lock.withLock { pageBundleCache[pageUrl] = widgets }
            Log.d(TAG, "initialize success api pageBundle size=${widgets.size} pageUrl=$pageUrl")
            EmbedAnalyticsTracker.beginPageIfNeeded(
                pageUrl = pageUrl,
                widgets = widgets,
                baseUrl = baseUrl,
                forceNewSession = forceRefresh,
            )
            lock.withLock { placedFolders[pageUrl] }?.let { EmbedAnalyticsTracker.addFolders(it, pageUrl = pageUrl, baseUrl = baseUrl) }
            null
        } else {
            val exception = result.exceptionOrNull()
            // The socket timeouts match the deadline, so a stalled request may end here first.
            val statusCode = when (exception) {
                is AppSdkDisabledException -> 403
                is SocketTimeoutException -> 408
                else -> 500
            }
            EmbedWidgetLoadError(
                statusCode = statusCode,
                message = exception?.message ?: "初始化失敗",
                pageUrl = pageUrl,
                position = EmbedPosition.BELOW_BUY_BUTTON,
                errorCode = if (exception is AppSdkDisabledException) ERROR_CODE_APP_SDK_DISABLED else null,
            ).also { Log.e(TAG, "initialize fail status=$statusCode errorCode=${it.errorCode} error=${it.message}") }
        }
    }

    suspend fun getWidgets(
        pageUrl: String,
        position: EmbedPosition,
    ): Result<List<EmbedWidgetItem>> = withContext(Dispatchers.IO) {
        val widgets = lock.withLock { pageBundleCache[pageUrl] } ?: run {
            Log.e(TAG, "getWidgets fail status=428 pageUrl=$pageUrl position=$position")
            return@withContext Result.failure(IllegalStateException("尚未 initialize，statusCode=428"))
        }

        // Mirrors the iOS SDK's filterWidgetsByPosition: FIXED_* positions return
        // only FloatingMedia widgets pinned there; regular positions exclude
        // FloatingMedia (its embedLocation field is unrelated to where it floats).
        val isFixedPosition = position.floatingMediaPositionValue() != null
        val filtered = if (isFixedPosition) {
            widgets.filter {
                it.layout.equals("floatingmedia", ignoreCase = true) && it.position == position
            }
        } else {
            widgets.filter { it.position == position }
                .filterNot { it.layout.equals("floatingmedia", ignoreCase = true) }
        }
        if (filtered.isEmpty()) {
            Log.w(TAG, "getWidgets empty status=204 pageUrl=$pageUrl position=$position")
            return@withContext Result.failure(NoSuchElementException("該版位無資料，statusCode=204"))
        }

        Log.d(TAG, "getWidgets success count=${filtered.size} pageUrl=$pageUrl position=$position")
        Result.success(filtered)
    }

    /**
     * Data for EmbedWidgetView(folderId = ...): one folder the App placed itself (home and custom
     * pages; any page can use it). The page must be initialized first, like position views; the
     * folder is then checked with /widget/embedMedia and shown only when it has media.
     * FloatingMedia folders are not supported here and return 204.
     *
     * Failures carry an [EmbedLoadException] with the statusCode: 422 invalid folderId,
     * 428 not initialized, 204 not found / no media / FloatingMedia, 408 timeout, 500 other errors.
     */
    suspend fun getFolderWidgets(
        pageUrl: String,
        folderId: String,
    ): Result<List<EmbedWidgetItem>> = withContext(Dispatchers.IO) {
        val trimmedId = folderId.trim()
        if (!EmbedApi.isValidFolderId(trimmedId)) {
            Log.e(TAG, "getFolderWidgets fail status=422 folderId=$folderId")
            return@withContext Result.failure<List<EmbedWidgetItem>>(
                EmbedLoadException(422, "folderId 格式錯誤：限 1-40 個英數字、'-' 或 '_'，statusCode=422")
            )
        }
        val baseUrl = lock.withLock {
            if (!pageBundleCache.containsKey(pageUrl)) null else baseUrlByPage[pageUrl] ?: DEFAULT_BASE_URL
        } ?: run {
            Log.e(TAG, "getFolderWidgets fail status=428 pageUrl=$pageUrl folderId=$trimmedId")
            return@withContext Result.failure<List<EmbedWidgetItem>>(EmbedLoadException(428, "尚未 initialize，statusCode=428"))
        }

        val lookup = lock.withLock { folderLookupCache[trimmedId] } ?: run {
            val fetched = withDeadline<Result<EmbedFolderLookup>>(FOLDER_LOOKUP_TIMEOUT_MS) {
                EmbedApi.fetchFolderLookup(baseUrl, trimmedId, FOLDER_LOOKUP_TIMEOUT_MS.toInt())
            } ?: return@withContext Result.failure<List<EmbedWidgetItem>>(
                EmbedLoadException(408, "embedMedia 超過 ${FOLDER_LOOKUP_TIMEOUT_MS}ms 未回應，statusCode=408")
            ).also { Log.e(TAG, "getFolderWidgets fail status=408 folderId=$trimmedId") }
            // A failed lookup is not kept, so the next load asks again.
            val value = fetched.getOrElse { error ->
                val status = if (error is SocketTimeoutException) 408 else 500
                Log.e(TAG, "getFolderWidgets fail status=$status folderId=$trimmedId error=${error.message}")
                return@withContext Result.failure<List<EmbedWidgetItem>>(EmbedLoadException(status, "${error.message ?: "embedMedia 失敗"}，statusCode=$status"))
            }
            lock.withLock { folderLookupCache[trimmedId] = value }
            value
        }

        when (lookup.outcome) {
            EmbedFolderLookup.Outcome.NOT_FOUND -> {
                Log.w(TAG, "getFolderWidgets empty status=204 folderId=$trimmedId reason=not_found")
                return@withContext Result.failure<List<EmbedWidgetItem>>(EmbedLoadException(204, "內容牆 $trimmedId 不存在或方案已到期，statusCode=204"))
            }
            EmbedFolderLookup.Outcome.NO_MEDIA -> {
                Log.w(TAG, "getFolderWidgets empty status=204 folderId=$trimmedId reason=no_media")
                return@withContext Result.failure<List<EmbedWidgetItem>>(EmbedLoadException(204, "內容牆 $trimmedId 沒有內容，statusCode=204"))
            }
            EmbedFolderLookup.Outcome.AVAILABLE -> Unit
        }
        if (lookup.layout.equals("floatingmedia", ignoreCase = true)) {
            Log.w(TAG, "getFolderWidgets empty status=204 folderId=$trimmedId reason=floating_media")
            return@withContext Result.failure<List<EmbedWidgetItem>>(
                EmbedLoadException(204, "浮窗影音內容牆 $trimmedId 不支援 EmbedWidgetView(folderId)，statusCode=204")
            )
        }

        val widget = EmbedWidgetItem(
            folderId = trimmedId,
            folderName = lookup.folderName ?: "內容牆",
            position = EmbedPosition.CUSTOMIZED,
            layout = lookup.layout,
            clickUrl = pageUrl,
            embedLocation = EmbedTrackingUrl.DEFAULT_MEDIUM,
        )
        lock.withLock {
            placedFolders[pageUrl] = placedFolders[pageUrl].orEmpty().filterNot { it.folderId == trimmedId } + widget
        }
        EmbedAnalyticsTracker.addFolders(listOf(widget), pageUrl = pageUrl, baseUrl = baseUrl)
        Log.d(TAG, "getFolderWidgets success folderId=$trimmedId layout=${lookup.layout} pageUrl=$pageUrl")
        Result.success(listOf(widget))
    }

    suspend fun clearCache(pageUrl: String? = null) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (pageUrl == null) {
                pageBundleCache.clear()
                placedFolders.clear()
                baseUrlByPage.clear()
            } else {
                pageBundleCache.remove(pageUrl)
                placedFolders.remove(pageUrl)
                baseUrlByPage.remove(pageUrl)
            }
            folderLookupCache.clear()
        }
    }

    fun notifyPageDidLeave(baseUrl: String = DEFAULT_BASE_URL) {
        EmbedAnalyticsTracker.endPageIfNeeded(baseUrl = baseUrl)
    }

    fun setMockPageBundle(pageUrl: String, widgets: List<EmbedWidgetItem>) {
        mockPageBundle[pageUrl] = widgets
    }

    fun clearMockPageBundle(pageUrl: String? = null) {
        if (pageUrl == null) mockPageBundle.clear() else mockPageBundle.remove(pageUrl)
    }

    /**
     * Runs a blocking request and returns its result, or null once timeoutMs pass first.
     * The request keeps running in the background until its own socket timeouts end it;
     * its late result is dropped. timeoutMs of 0 or less waits without a limit.
     */
    private suspend fun <T : Any> withDeadline(timeoutMs: Long, request: () -> T): T? {
        if (timeoutMs <= 0) return request()
        val pending = requestScope.async { request() }
        return withTimeoutOrNull(timeoutMs) { pending.await() } ?: run {
            pending.cancel()
            null
        }
    }

    private fun isSecretValid(secret: String): Boolean {
        return try {
            Base64.decode(secret, Base64.DEFAULT).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /**
     * Extracts page ID from page URL using 91APP rules, mirroring the iOS SDK's
     * extractPageIdFromPageUrl:
     *  - /SalePage/Index/{id}   -> "{id}"
     *  - /SalePageCategory/{id} -> "category_{id}"
     *  - / or /v2/official      -> "home"（首頁）
     *  - /page/{id}             -> "page_{id}"（自訂頁）
     *  - any other path         -> "page_{path joined by _}"（自訂頁）
     * Path segment matching is case-insensitive. Home and custom pages have no widgets in
     * pageBundle: the App places them with EmbedWidgetView(folderId = ...). A SalePage /
     * SalePageCategory URL without an id is invalid.
     */
    internal fun extractPageId(pageUrl: String): String? = resolvePage(pageUrl)?.first

    /** The kind of 91APP page a URL is, by the rules of extractPageId; null when it cannot be initialized. */
    @JvmStatic
    fun pageType(pageUrl: String): EmbedPageType? = resolvePage(pageUrl)?.second

    private fun resolvePage(pageUrl: String): Pair<String, EmbedPageType>? {
        return runCatching {
            val url = URL(pageUrl)
            // Decoded like the iOS SDK's URL.pathComponents ("a%20b" -> "a b").
            val components = url.path.split("/").filter { it.isNotEmpty() }.map(::decodePathSegment)
            val lowercased = components.map { it.lowercase() }

            val indexPosition = lowercased.indexOf("index")
            if (indexPosition != -1 && indexPosition + 1 < components.size) {
                return@runCatching components[indexPosition + 1] to EmbedPageType.PRODUCT
            }

            val categoryPosition = lowercased.indexOf("salepagecategory")
            if (categoryPosition != -1 && categoryPosition + 1 < components.size) {
                // Category pages must carry the "category_" prefix to match the web
                // side's getPageInfo lookup key; a bare id returns an empty pageBundle.
                return@runCatching "category_" + components[categoryPosition + 1] to EmbedPageType.CATEGORY
            }

            // Home and custom pages need a real shop URL; a product or category URL
            // missing its id stays invalid instead of turning into a custom page.
            val scheme = url.protocol.lowercase()
            if (scheme != "http" && scheme != "https") return@runCatching null
            if (url.host.isNullOrEmpty()) return@runCatching null
            if ("salepage" in lowercased || "salepagecategory" in lowercased) return@runCatching null

            var rest = components
            if (rest.firstOrNull()?.lowercase() == "v2") rest = rest.drop(1)
            if (rest.firstOrNull()?.lowercase() == "official") rest = rest.drop(1)
            if (rest.isEmpty()) return@runCatching "home" to EmbedPageType.HOME

            val pagePosition = rest.indexOfFirst { it.lowercase() == "page" }
            if (pagePosition != -1 && pagePosition + 1 < rest.size) {
                return@runCatching "page_" + sanitizedPageKey(rest.drop(pagePosition + 1)) to EmbedPageType.CUSTOM
            }
            "page_" + sanitizedPageKey(rest) to EmbedPageType.CUSTOM
        }.getOrNull()
    }

    private fun decodePathSegment(segment: String): String =
        runCatching { java.net.URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment)

    /** Same as the iOS SDK: letters, digits, '-' and '_' kept, anything else becomes '-', at most 100 characters. */
    private fun sanitizedPageKey(parts: List<String>): String {
        val joined = parts.joinToString("_")
        val builder = StringBuilder()
        var i = 0
        while (i < joined.length) {
            val codePoint = joined.codePointAt(i)
            builder.append(if (Character.isLetterOrDigit(codePoint) || codePoint == '-'.code || codePoint == '_'.code) String(Character.toChars(codePoint)) else "-")
            i += Character.charCount(codePoint)
        }
        val key = builder.toString()
        return if (key.codePointCount(0, key.length) <= 100) key else key.substring(0, key.offsetByCodePoints(0, 100))
    }
}
