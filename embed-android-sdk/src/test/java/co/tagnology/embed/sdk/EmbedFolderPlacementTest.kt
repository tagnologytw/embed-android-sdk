package co.tagnology.embed.sdk

import android.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Collections

/**
 * Home and custom pages: page IDs, EmbedWidgetView(folderId = ...) data and analytics,
 * mirroring the iOS SDK's EmbedFolderPlacementTests (1.0.22).
 */
@RunWith(RobolectricTestRunner::class)
class EmbedFolderPlacementTest {
    private lateinit var server: MockWebServer
    private lateinit var baseUrl: String

    private val mid = "41461"
    private val secret = Base64.encodeToString(ByteArray(32) { it.toByte() }, Base64.NO_WRAP)
    private val homeUrl = "https://partnertest7.91app.com/"
    private val customUrl = "https://partnertest7.91app.com/page/summer-sale"
    private val productUrl = "https://partnertest7.91app.com/SalePage/Index/9394400"

    /** folderId -> embedMedia response (status, body). Unknown folders get 404. */
    private val folders = Collections.synchronizedMap(mutableMapOf<String, Pair<Int, String>>())
    private val requests = Collections.synchronizedList(mutableListOf<RecordedRequest>())
    private var now = 1_000_000L

    @Before
    fun setup() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/widget/pageBundle") ->
                        MockResponse().setBody(JSONObject().put("pageBundle", JSONArray()).toString())
                    path.startsWith("/api/widget/embedMedia") -> {
                        val folderId = request.requestUrl?.queryParameter("folderId").orEmpty()
                        val (status, body) = folders[folderId] ?: (404 to "{}")
                        MockResponse().setResponseCode(status).setBody(body)
                    }
                    else -> MockResponse().setResponseCode(200)
                }
            }
        }
        server.start()
        baseUrl = server.url("/api").toString()

        EmbedAnalyticsTracker.resetForTests()
        EmbedAnalyticsTracker.setAsyncExecutorForTests { job -> job() }
        EmbedAnalyticsTracker.setNowProviderForTests { now }
        runBlocking { EmbedAndroidSDK.clearCache() }
    }

    @After
    fun teardown() {
        EmbedAnalyticsTracker.resetForTests()
        runBlocking { EmbedAndroidSDK.clearCache() }
        server.shutdown()
    }

    private fun folder(id: String, layout: String = "Highlight", mediaCount: Int = 1, name: String = "精選動態") {
        val media = JSONArray().apply { repeat(mediaCount) { put(JSONObject().put("id", "m$it")) } }
        folders[id] = 200 to JSONObject()
            .put("folderName", name)
            .put("setting", JSONObject().put("layout", layout))
            .put("mediaList", media)
            .toString()
    }

    private fun initialize(pageUrl: String, forceRefresh: Boolean = true) = runBlocking {
        EmbedAndroidSDK.initialize(pageUrl, mid, secret, baseUrl, forceRefresh = forceRefresh)
    }

    private fun loadFolder(pageUrl: String, folderId: String) = runBlocking {
        EmbedAndroidSDK.getFolderWidgets(pageUrl, folderId)
    }

    private fun statusOf(result: Result<*>): Int = (result.exceptionOrNull() as EmbedLoadException).statusCode

    private fun embedMediaRequests() = requests.filter { it.path.orEmpty().startsWith("/api/widget/embedMedia") }

    private fun logs(action: String): List<JSONObject> = requests
        .filter { it.path == "/api/widget/log" }
        .map { JSONObject(it.body.clone().readUtf8()) }
        .filter { it.getString("action") == action }
        .map { it.getJSONObject("info") }

    // Page IDs

    @Test
    fun productAndCategoryRulesAreUnchanged() {
        assertEquals("9394400", EmbedAndroidSDK.extractPageId(productUrl))
        assertEquals("category_492435", EmbedAndroidSDK.extractPageId("https://shop.example.com/v2/official/SalePageCategory/492435"))
        assertEquals(EmbedPageType.PRODUCT, EmbedAndroidSDK.pageType(productUrl))
        assertEquals(EmbedPageType.CATEGORY, EmbedAndroidSDK.pageType("https://shop.example.com/SalePageCategory/492435"))
    }

    @Test
    fun homePageUrls() {
        listOf(
            "https://partnertest7.91app.com",
            "https://partnertest7.91app.com/",
            "https://partnertest7.91app.com/v2/official",
            "https://partnertest7.91app.com/v2/official/",
            "https://partnertest7.91app.com/?utm_source=x",
            "https://partnertest7.91app.com/V2/Official",
        ).forEach { url ->
            assertEquals(url, "home", EmbedAndroidSDK.extractPageId(url))
            assertEquals(url, EmbedPageType.HOME, EmbedAndroidSDK.pageType(url))
            assertTrue(EmbedAndroidSDK.pageType(url)!!.placesWidgetsByFolderId)
        }
    }

    @Test
    fun customPageUrls() {
        assertEquals("page_summer-sale", EmbedAndroidSDK.extractPageId(customUrl))
        assertEquals("page_123", EmbedAndroidSDK.extractPageId("https://shop.example.com/v2/official/page/123"))
        assertEquals("page_brand_story", EmbedAndroidSDK.extractPageId("https://shop.example.com/brand/story"))
        assertEquals("page_a-b", EmbedAndroidSDK.extractPageId("https://shop.example.com/page/a%20b"))
        assertEquals(EmbedPageType.CUSTOM, EmbedAndroidSDK.pageType(customUrl))
        assertEquals(false, EmbedPageType.PRODUCT.placesWidgetsByFolderId)
    }

    @Test
    fun invalidUrlsStayInvalid() {
        listOf(
            "not a url",
            "ftp://shop.example.com/",
            "https://shop.example.com/SalePage",
            "https://shop.example.com/SalePage/Index",
            "https://shop.example.com/SalePageCategory",
        ).forEach { url ->
            assertNull(url, EmbedAndroidSDK.extractPageId(url))
        }
    }

    @Test
    fun parseFolderLookup() {
        val available = EmbedApi.parseFolderLookup(200, """{"folderName":"A","setting":{"layout":"Grid"},"mediaList":[{}]}""")
        assertEquals(EmbedFolderLookup(EmbedFolderLookup.Outcome.AVAILABLE, "A", "Grid"), available)
        assertEquals(EmbedFolderLookup.Outcome.NO_MEDIA, EmbedApi.parseFolderLookup(200, """{"mediaList":[]}""").outcome)
        assertEquals(EmbedFolderLookup.Outcome.NOT_FOUND, EmbedApi.parseFolderLookup(404, null).outcome)
    }

    // Initialize

    @Test
    fun homePageInitializes() {
        assertNull(initialize(homeUrl))
        assertNull(initialize(customUrl))
    }

    // Folder views

    @Test
    fun folderShowsAsCustomizedWidget() {
        folder("folder-a", layout = "Grid", name = "Grid 牆")
        initialize(homeUrl)

        val widget = loadFolder(homeUrl, "folder-a").getOrThrow().single()

        assertEquals("folder-a", widget.folderId)
        assertEquals("Grid 牆", widget.folderName)
        assertEquals(EmbedPosition.CUSTOMIZED, widget.position)
        assertEquals("CUSTOMIZED", widget.embedLocation)
        assertEquals("Grid", widget.layout)
        assertTrue(embedMediaRequests().single().path!!.contains("folderId=folder-a&limit=1"))
    }

    @Test
    fun folderWithoutMediaReturnsNoData() {
        folder("folder-empty", mediaCount = 0)
        initialize(homeUrl)
        assertEquals(204, statusOf(loadFolder(homeUrl, "folder-empty")))
    }

    @Test
    fun missingFolderReturnsNoData() {
        initialize(homeUrl)
        assertEquals(204, statusOf(loadFolder(homeUrl, "folder-missing")))
    }

    @Test
    fun floatingMediaFolderIsNotSupported() {
        folder("folder-floating", layout = "FloatingMedia")
        initialize(homeUrl)
        assertEquals(204, statusOf(loadFolder(homeUrl, "folder-floating")))
    }

    @Test
    fun invalidFolderIdIsRejectedWithoutRequest() {
        initialize(homeUrl)
        assertEquals(422, statusOf(loadFolder(homeUrl, "bad id!")))
        assertTrue(embedMediaRequests().isEmpty())
    }

    @Test
    fun folderBeforeInitializeReturnsNotInitialized() {
        folder("folder-a")
        assertEquals(428, statusOf(loadFolder(homeUrl, "folder-a")))
        assertTrue(embedMediaRequests().isEmpty())
    }

    @Test
    fun serverErrorIsReportedAndRetriedOnNextLoad() {
        folders["folder-a"] = 500 to "{}"
        initialize(homeUrl)
        assertEquals(500, statusOf(loadFolder(homeUrl, "folder-a")))

        folder("folder-a")
        assertTrue(loadFolder(homeUrl, "folder-a").isSuccess)
        assertEquals(2, embedMediaRequests().size)
    }

    @Test
    fun lookupIsSharedUntilPageIsInitializedAgain() {
        folder("folder-a")
        initialize(homeUrl)
        loadFolder(homeUrl, "folder-a").getOrThrow()
        loadFolder(homeUrl, "folder-a").getOrThrow()
        assertEquals(1, embedMediaRequests().size)

        initialize(homeUrl, forceRefresh = true)
        loadFolder(homeUrl, "folder-a").getOrThrow()
        assertEquals(2, embedMediaRequests().size)
    }

    @Test
    fun customizedPageBundleItemIsNotAPositionWidget() = runBlocking {
        val body = JSONObject().put(
            "pageBundle",
            JSONArray().put(
                JSONObject().put("folderId", "f1").put("folderName", "x").put("embedLocation", "CUSTOMIZED").put("layout", "Grid")
            ),
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(body.toString())
        }
        initialize(productUrl)
        assertTrue(EmbedAndroidSDK.getWidgets(productUrl, EmbedPosition.CUSTOMIZED).isFailure)
    }

    // Analytics and tracking

    @Test
    fun placedFoldersAreLoggedLikePageBundleWidgets() {
        folder("folder-a")
        folder("folder-b")
        initialize(homeUrl)
        assertTrue("home pageBundle has no folders, so no PAGE_VIEW yet", logs("PAGE_VIEW").isEmpty())

        val a = loadFolder(homeUrl, "folder-a").getOrThrow().single()
        loadFolder(homeUrl, "folder-b").getOrThrow()
        loadFolder(homeUrl, "folder-a").getOrThrow()

        val pageViews = logs("PAGE_VIEW")
        assertEquals(2, pageViews.size)
        assertEquals("folder-a", pageViews[0].getJSONArray("folderIds").getString(0))
        assertEquals("folder-b", pageViews[1].getJSONArray("folderIds").getString(0))
        assertEquals(homeUrl, pageViews[0].getString("page"))

        assertTrue(EmbedAnalyticsTracker.markWidgetVisible(a, baseUrl))
        val embedView = logs("EMBED_VIEW").single()
        assertEquals("folder-a", embedView.getString("folderId"))
        assertEquals("CUSTOMIZED", embedView.getString("embedLocation"))

        now += 10_000
        EmbedAndroidSDK.notifyPageDidLeave(baseUrl)
        assertEquals(listOf("folder-a", "folder-b"), logs("DWELL_TIME").map { it.getString("folderId") })
    }

    @Test
    fun forceRefreshKeepsPlacedFoldersInAnalytics() {
        folder("folder-a")
        initialize(homeUrl)
        loadFolder(homeUrl, "folder-a").getOrThrow()

        now += 10_000
        initialize(homeUrl, forceRefresh = true)

        assertEquals("previous session's DWELL_TIME", 1, logs("DWELL_TIME").size)
        assertEquals("new session logs the placed folder again", 2, logs("PAGE_VIEW").size)

        now += 10_000
        EmbedAndroidSDK.notifyPageDidLeave(baseUrl)
        assertEquals(2, logs("DWELL_TIME").size)
    }

    @Test
    fun switchingPageSendsPreviousPageDwellTimeOnce() {
        folder("folder-a")
        initialize(homeUrl)
        loadFolder(homeUrl, "folder-a").getOrThrow()

        now += 8_000
        initialize(productUrl)
        EmbedAndroidSDK.notifyPageDidLeave(baseUrl) // late leave of the home page: product page stay is 0s

        val dwell = logs("DWELL_TIME")
        assertEquals(1, dwell.size)
        assertEquals(homeUrl, dwell[0].getString("page"))
        assertEquals(8_000, dwell[0].getLong("dwellTime"))
    }

    @Test
    fun shortStayIsNotSentOnPageSwitch() {
        folder("folder-a")
        initialize(homeUrl)
        loadFolder(homeUrl, "folder-a").getOrThrow()

        now += 3_000
        initialize(customUrl)
        assertTrue(logs("DWELL_TIME").isEmpty())
    }

    @Test
    fun widgetClickTrackingUrlUsesCustomized() {
        val url = EmbedTrackingUrl.forWidgetClick(
            pageUrl = homeUrl,
            folderId = "folder-a",
            folderName = "精選動態",
            embedLocation = "CUSTOMIZED",
            mediaId = "m1",
        )!!
        assertTrue(url, url.startsWith(homeUrl + "?"))
        assertTrue(url, url.contains("utm_medium=CUSTOMIZED"))
        assertTrue(url, url.contains("utm_id=folder-a"))
        assertTrue(url, url.contains("utm_content=m1"))
    }
}
