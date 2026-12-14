package co.tagnology.embed.demo

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.tagnology.embed.sdk.EmbedAndroidSDK
import co.tagnology.embed.sdk.EmbedWidgetView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * 91APP App 首頁／自訂頁置入範例（SDK v1.0.13 起）
 *
 * 首頁與自訂頁沒有固定版位：App 自己決定把內容牆放在哪裡，用 folderId 指定要放哪一面牆。
 * 1. 進頁時照常呼叫 EmbedAndroidSDK.initialize(pageUrl, mid, secret, forceRefresh = true)，流程與商品頁相同。
 * 2. 在版面中想放的位置放 EmbedWidgetView(folderId, pageUrl, onError, onClick)（4 個參數皆必填），
 *    一面牆一個 view，可放多個。
 * 3. 內容牆不存在、沒有素材、是影音浮窗（首頁／自訂頁不支援）或頁面未初始化時，
 *    view 高度為 0 並呼叫 onError（error.folderId 為該 folderId），不會留下空白。
 *
 * 數據追蹤（與商品頁相同，App 不需另外送事件）：
 * ① SDK 自動送出 PAGE_VIEW（頁面有內容牆）、EMBED_VIEW（內容牆進入畫面，embedLocation=CUSTOMIZED）、
 *    DWELL_TIME（離開頁面，停留超過 5 秒）。App 離開頁面時呼叫 EmbedAndroidSDK.notifyPageDidLeave()；
 *    換到下一頁 initialize 時 SDK 也會先補送上一頁的 DWELL_TIME。Logcat 搜尋 [EmbedAnalytics] 可看到送出內容。
 * ② 商品連結點擊：EmbedAndroidSDK.setLinkClickHandler 的 click.trackingUrl（utm_medium=LINK），見 MainActivity.kt。
 * ③ 內容牆點擊：EmbedWidgetView 的 onClick → click.trackingUrl（目前頁面網址 + UTM，utm_medium=CUSTOMIZED）。
 * 右上角「追蹤紀錄」列出 ②③ 與離開頁面的紀錄，方便對照。
 *
 * folderId 以 partnertest7（mid 41461）的內容牆為例；此 payloadSecret 僅供測試環境使用。
 *
 * 直接開啟首頁範例：
 *   adb shell am start -n co.tagnology.embed.demo/.MainActivity --es startScreen home --ez nativeProductLinks true
 */

private const val DEMO_MID = "41461"
private const val DEMO_SECRET = "ouzHR2algjnEqBV42n+dGDAUejipDTlGFHHZuFqss+4="
private const val HOME_URL = "https://partnertest7.91app.com/"
private const val CUSTOM_PAGE_URL = "https://partnertest7.91app.com/page/summer-sale"

/** 91APP 後台設定的內容牆（folderId） */
private object DemoFolder {
    const val HIGHLIGHT = "1qx9bub1mmuh2qe3"   // 精選動態 Highlight
    const val GRID = "1xh7q372ashlmmudhf4"     // 固定網格 Grid
    const val SHOWCASE = "1qx9bub1mmuh24y5"    // 櫥窗 Showcase
    const val FLOATING = "1qx9bub1mmuh7bm6"    // 影音浮窗：首頁不支援，會收到 onError 204
}

@Composable
fun HomePageExampleScreen(onBack: () -> Unit) {
    var showCustomPage by remember { mutableStateOf(false) }
    if (showCustomPage) {
        CustomPageExampleScreen(onBack = { showCustomPage = false })
        return
    }
    BackHandler(onBack = onBack)

    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // 每次進入首頁（含從自訂頁、商品頁返回）都以首頁網址重新初始化
        val error = EmbedAndroidSDK.initialize(
            pageUrl = HOME_URL,
            mid = DEMO_MID,
            secret = DEMO_SECRET,
            forceRefresh = true,
        )
        if (error != null) {
            DemoTrackingLog.add("首頁初始化失敗", "statusCode=${error.statusCode} ${error.message}")
        } else {
            DemoTrackingLog.add("首頁初始化成功", "pageUrl=$HOME_URL")
        }
        initialized = error == null
    }
    DisposableEffect(Unit) {
        onDispose {
            // 數據追蹤 ①：離開頁面送 DWELL_TIME（停留超過 5 秒才會送）
            EmbedAndroidSDK.notifyPageDidLeave()
            DemoTrackingLog.add("離開首頁", "notifyPageDidLeave()")
        }
    }

    DemoPageScaffold(title = "首頁", onBack = onBack) {
        HomeBanner()

        // 置入 1：Banner 下方放精選動態
        if (initialized) DemoFolderEmbed(DemoFolder.HIGHLIGHT, HOME_URL)

        HomeCategoryRow()
        HomeProductGrid(title = "本週熱銷")

        // 置入 2：商品區塊之間放固定網格
        if (initialized) DemoFolderEmbed(DemoFolder.GRID, HOME_URL)

        HomeProductGrid(title = "新品上市")

        // 置入 3：頁尾前放櫥窗
        if (initialized) {
            DemoFolderEmbed(DemoFolder.SHOWCASE, HOME_URL)
            // 不支援的影音浮窗：不顯示、不佔空間，只回 onError
            DemoFolderEmbed(DemoFolder.FLOATING, HOME_URL)
        }

        Button(
            onClick = { showCustomPage = true },
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { Text("前往自訂頁（夏季特賣）") }
    }
}

/** 自訂頁：同樣由 App 決定位置，pageUrl 換成自訂頁網址。 */
@Composable
private fun CustomPageExampleScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val error = EmbedAndroidSDK.initialize(
            pageUrl = CUSTOM_PAGE_URL,
            mid = DEMO_MID,
            secret = DEMO_SECRET,
            forceRefresh = true,
        )
        if (error != null) {
            DemoTrackingLog.add("自訂頁初始化失敗", "statusCode=${error.statusCode} ${error.message}")
        } else {
            DemoTrackingLog.add("自訂頁初始化成功", "pageUrl=$CUSTOM_PAGE_URL")
        }
        initialized = error == null
    }
    DisposableEffect(Unit) {
        onDispose {
            EmbedAndroidSDK.notifyPageDidLeave()
            DemoTrackingLog.add("離開自訂頁", "notifyPageDidLeave()")
        }
    }

    DemoPageScaffold(title = "夏季特賣", onBack = onBack) {
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.horizontalGradient(listOf(Color(0xFFFF9800), Color(0xFFE91E63))),
                    RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text("夏季特賣", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }

        if (initialized) DemoFolderEmbed(DemoFolder.GRID, CUSTOM_PAGE_URL)

        HomeProductGrid(title = "特賣商品")
    }
}

/** 一面內容牆：EmbedWidgetView(folderId, pageUrl, onError, onClick)，4 個參數皆必填。 */
@Composable
private fun DemoFolderEmbed(folderId: String, pageUrl: String) {
    EmbedWidgetView(
        folderId = folderId,
        pageUrl = pageUrl,
        onError = { error ->
            DemoTrackingLog.add("onError", "folder=${error.folderId ?: "-"} statusCode=${error.statusCode} ${error.message}")
        },
        onClick = { click ->
            // 數據追蹤 ③：內容牆點擊，trackingUrl = 目前頁面網址 + UTM（utm_medium=CUSTOMIZED）
            DemoTrackingLog.add(
                "內容牆點擊",
                "folder=${click.folderId} position=${click.position} mediaId=${click.mediaId ?: "-"}\ntrackingUrl=${click.trackingUrl}",
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

// region Demo 追蹤紀錄（非 SDK，App 端自行實作的示意）

object DemoTrackingLog {
    data class Entry(val time: Long, val title: String, val detail: String)

    val entries = mutableStateListOf<Entry>()

    fun add(title: String, detail: String) {
        Log.d("DemoTracking", "$title $detail")
        val entry = Entry(System.currentTimeMillis(), title, detail)
        android.os.Handler(android.os.Looper.getMainLooper()).post { entries.add(0, entry) }
    }
}

@Composable
private fun DemoTrackingLogDialog(onDismiss: () -> Unit) {
    val format = remember { SimpleDateFormat("HH:mm:ss", Locale.TAIWAN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("關閉") } },
        title = { Text("追蹤紀錄") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "PAGE_VIEW／EMBED_VIEW／DWELL_TIME 由 SDK 自動送出，請在 Logcat 搜尋 [EmbedAnalytics]。" +
                        "以下為 App 收到的 onClick、商品連結 trackingUrl 與頁面事件。",
                    fontSize = 12.sp,
                    color = Color.Gray,
                )
                DemoTrackingLog.entries.forEach { entry ->
                    Spacer(Modifier.height(10.dp))
                    Text("${format.format(Date(entry.time))}  ${entry.title}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    SelectionContainer {
                        Text(entry.detail, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        },
    )
}

// endregion

// region 首頁示意版面（非 SDK）

@Composable
private fun DemoPageScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    var showLog by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFF2F2F7))) {
        Row(
            modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("‹ 返回") }
            Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            TextButton(onClick = { showLog = true }) { Text("追蹤紀錄 ${DemoTrackingLog.entries.size}") }
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content()
        }
    }
    if (showLog) DemoTrackingLogDialog(onDismiss = { showLog = false })
}

@Composable
private fun HomeBanner() {
    Box(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .height(160.dp)
            .background(
                Brush.linearGradient(listOf(Color(0xFF2196F3), Color(0xFF9C27B0))),
                RoundedCornerShape(12.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("年終慶", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("全館 85 折起", color = Color.White, fontSize = 16.sp)
        }
    }
}

@Composable
private fun HomeCategoryRow() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        listOf("上衣", "包款", "鞋款", "保養", "禮盒").forEach { name ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(48.dp).background(Color.White, CircleShape))
                Spacer(Modifier.height(6.dp))
                Text(name, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun HomeProductGrid(title: String) {
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        (1..4).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { index ->
                    Column(modifier = Modifier.weight(1f).background(Color.White).padding(8.dp)) {
                        Box(Modifier.fillMaxWidth().height(120.dp).background(Color(0x33888888)))
                        Spacer(Modifier.height(6.dp))
                        Text("${title}商品 $index", fontSize = 12.sp)
                        Text("NT$990", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Red)
                    }
                }
            }
        }
    }
}

// endregion
