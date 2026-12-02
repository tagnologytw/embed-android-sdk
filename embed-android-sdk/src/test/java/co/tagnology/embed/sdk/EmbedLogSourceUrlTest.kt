package co.tagnology.embed.sdk

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EmbedLogSourceUrlTest {
    @Test
    fun displayUrlCarriesAppSourceBeforePage() {
        val widget = EmbedWidgetItem(
            folderId = "folder-a",
            folderName = "Folder A",
            position = EmbedPosition.BELOW_BUY_BUTTON,
            clickUrl = "https://shop.91app.com/SalePage/Index/1",
        )
        val url = buildEmbedDisplayUrl(widget, "https://shop.91app.com/SalePage/Index/1?utm_source=x")
        assertEquals(
            "https://embed.tagnology.co/display?folderId=folder-a&channel=app&os=android&page=https://shop.91app.com/SalePage/Index/1",
            url,
        )
        val uri = Uri.parse(url)
        assertEquals("app", uri.getQueryParameter("channel"))
        assertEquals("android", uri.getQueryParameter("os"))
    }

    @Test
    fun lightboxUrlCarriesAppSourceBeforePage() {
        assertEquals(
            "https://embed.tagnology.co/lightBox?channel=app&os=android&page=https://shop.91app.com/SalePage/Index/1",
            buildLightboxUrl("https://shop.91app.com/SalePage/Index/1"),
        )
    }
}
