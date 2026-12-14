package co.tagnology.embed.sdk

enum class EmbedPosition {
    BELOW_BUY_BUTTON,
    BELOW_MAIN_PRODUCT_INFO,
    ABOVE_RECOMMENDATION,
    ABOVE_FILTER,

    // 浮窗影音固定版位（FloatingMedia），與 iOS SDK 對齊
    FIXED_BOTTOM_LEFT,
    FIXED_BOTTOM_RIGHT,
    FIXED_TOP_LEFT,
    FIXED_TOP_RIGHT,
    FIXED_CENTER_LEFT,
    FIXED_CENTER_RIGHT,

    /**
     * 首頁／自訂頁由 App 自行放置的內容牆（EmbedWidgetView(folderId = ...)）。
     * 只出現在 onClick / 連結點擊回報的 position 與 EMBED_VIEW 的 embedLocation，
     * 傳給 EmbedWidgetView(position = CUSTOMIZED) 不會有資料（204）。與網頁 91app.js 的 CUSTOMIZED 相同。
     */
    CUSTOMIZED,
}

/**
 * The kind of page passed to EmbedAndroidSDK.initialize(pageUrl, ...).
 * - PRODUCT / CATEGORY: widgets come from pageBundle and are shown with EmbedWidgetView(position = ...).
 * - HOME / CUSTOM: the App places each widget itself with EmbedWidgetView(folderId = ...);
 *   FloatingMedia (FIXED_*) is not supported on these pages.
 */
enum class EmbedPageType {
    PRODUCT,
    CATEGORY,
    HOME,
    CUSTOM;

    /** true for pages whose widgets are placed by the App with EmbedWidgetView(folderId = ...). */
    val placesWidgetsByFolderId: Boolean
        get() = this == HOME || this == CUSTOM
}

/**
 * Maps a FIXED_* position to the pageBundle "floatingMediaPosition" value
 * (e.g. FIXED_BOTTOM_RIGHT -> "BottomRight"), mirroring the iOS SDK's
 * getFloatingMediaPositionForEmbedPosition. Returns null for regular positions.
 */
internal fun EmbedPosition.floatingMediaPositionValue(): String? = when (this) {
    EmbedPosition.FIXED_BOTTOM_LEFT -> "BottomLeft"
    EmbedPosition.FIXED_BOTTOM_RIGHT -> "BottomRight"
    EmbedPosition.FIXED_TOP_LEFT -> "TopLeft"
    EmbedPosition.FIXED_TOP_RIGHT -> "TopRight"
    EmbedPosition.FIXED_CENTER_LEFT -> "CenterLeft"
    EmbedPosition.FIXED_CENTER_RIGHT -> "CenterRight"
    else -> null
}

internal fun embedPositionForFloatingMediaPosition(value: String?): EmbedPosition? = when (value) {
    "BottomLeft" -> EmbedPosition.FIXED_BOTTOM_LEFT
    "BottomRight" -> EmbedPosition.FIXED_BOTTOM_RIGHT
    "TopLeft" -> EmbedPosition.FIXED_TOP_LEFT
    "TopRight" -> EmbedPosition.FIXED_TOP_RIGHT
    "CenterLeft" -> EmbedPosition.FIXED_CENTER_LEFT
    "CenterRight" -> EmbedPosition.FIXED_CENTER_RIGHT
    else -> null
}

/**
 * @property statusCode 204 no data, 403 App SDK not enabled, 408 timeout, 422 bad input,
 *           428 not initialized, 500 other errors.
 * @property folderId The folder of an EmbedWidgetView(folderId = ...) that failed; null for
 *           position views. For a folderId view [position] is CUSTOMIZED.
 * @property errorCode Server error code when there is one, e.g.
 *           EmbedAndroidSDK.ERROR_CODE_APP_SDK_DISABLED ("APP_SDK_DISABLED") with statusCode 403.
 */
data class EmbedWidgetLoadError(
    val statusCode: Int,
    val message: String,
    val pageUrl: String,
    val position: EmbedPosition,
    val errorCode: String? = null,
    val folderId: String? = null,
)

/**
 * @property trackingUrl The page URL with the same UTM the web script adds when a widget is
 *           clicked, for example `https://{shop}/SalePage/Index/{id}?utm_source=embed_tagnology&utm_id=...`.
 *           A value the SDK does not have is left empty (for example `utm_content=`).
 *           null when the page URL is not http(s).
 */
data class EmbedWidgetClick(
    val folderId: String,
    val folderName: String,
    val position: EmbedPosition,
    val mediaId: String?,
    val url: String,
    val trackingUrl: String? = null,
)

data class EmbedWidgetEvent(
    val type: String,
    val payloadJson: String,
)

data class EmbedWidgetItem(
    val folderId: String,
    val folderName: String,
    val position: EmbedPosition,
    val html: String? = null,
    val layout: String? = null,
    val clickUrl: String,
    val mediaId: String? = null,
    val floatingMediaPosition: String? = null,
    /** pageBundle embedLocation as sent (utm_medium of the click tracking URL, like the web). */
    val embedLocation: String? = null,
)

/** A load failure with its EmbedWidgetLoadError statusCode. */
internal class EmbedLoadException(val statusCode: Int, message: String) : Exception(message)
