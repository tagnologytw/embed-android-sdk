# embed-android-sdk

Tagnology Android 內容牆 SDK（電商頁面嵌入）

## 目前完成

- `EmbedAndroidSDK.initialize(...)` 初始化流程
- `EmbedWidgetView(...)` 內容牆 composable
- 4 個標準版位（不含浮窗影音）
  - `BELOW_BUY_BUTTON`：加入購物車下方
  - `BELOW_MAIN_PRODUCT_INFO`：詳細資訊上方（商品主資訊後）
  - `ABOVE_RECOMMENDATION`：相關推薦上方
  - `ABOVE_FILTER`：分類頁過濾器上方
- `demo` app（對齊 iOS `ectest` 的展示用途）
- ⭐ **`trackingUrl`（v1.0.10 新增）**：點擊版位、點擊商品連結時回傳 SDK 組好完整 UTM 的網址，見 [點擊追蹤網址 trackingUrl](#-點擊追蹤網址-trackingurlv1010-新增)
- ⭐ **首頁／自訂頁置入（v1.0.13 新增）**：App 自己決定位置，以 `EmbedWidgetView(folderId, pageUrl, onError, onClick)` 放內容牆，見 [首頁／自訂頁置入](#-首頁自訂頁置入v1013-新增)

## 專案結構

- `embed-android-sdk/`：SDK module
- `demo/`：示範 App（首頁／自訂頁置入範例：`demo/src/main/java/co/tagnology/embed/demo/HomePageExample.kt`）
- `../example-project/`：以 JitPack 依賴方式整合的最小範例（`useLocalSdk=true` 時改吃本機 SDK 原始碼）

## ⭐ 點擊追蹤網址 trackingUrl（v1.0.10 新增）

> App 可直接用 `trackingUrl` 裡的 UTM 做成效追蹤，與網頁版網址帶 UTM 的做法相同，不需要自己組網址。與 iOS SDK 1.0.19 行為相同。

| 事件 | 從哪裡拿 | `trackingUrl` 的網址本體 | `utm_medium` |
|---|---|---|---|
| 點擊版位（貼文） | `EmbedWidgetView` 的 `onClick` → `EmbedWidgetClick.trackingUrl` | 目前頁面（`EmbedWidgetView` 的 `pageUrl`） | 版位的 embedLocation |
| 點擊商品連結（版位或 Lightbox 內） | `EmbedAndroidSDK.setLinkClickHandler` → `EmbedLinkClick.trackingUrl` | 被點擊的商品連結 | `LINK` |

```kotlin
// 1. 點擊版位
EmbedWidgetView(
    pageUrl = pageUrl,
    position = EmbedAndroidSDK.BELOW_BUY_BUTTON,
    onClick = { click ->
        // click.trackingUrl 例：https://{shop}/SalePage/Index/{目前頁 id}?utm_source=embed_tagnology&utm_id=...&utm_content=...&utm_medium=BELOW_BUY_BUTTON&utm_campaign=...&utm_term=...
        analytics.track(click.trackingUrl)
    },
)

// 2. 點擊商品連結（Application.onCreate() 設定一次）
EmbedAndroidSDK.setLinkClickHandler { click ->
    // click.trackingUrl 例：https://{shop}/SalePage/Index/{商品 id}?utm_source=embed_tagnology&utm_content=...&utm_medium=LINK&utm_id=...&utm_campaign=...&utm_term=...
    analytics.track(click.trackingUrl)
    navigator.toNavigator(click.url)   // 導頁用 click.url（原始連結）或 trackingUrl 皆可
}
```

```java
// Java
EmbedAndroidSDK.setLinkClickHandler(click -> {
    analytics.track(click.getTrackingUrl());
    return navigator.toNavigator(click.getUrl());
});
```

共同規則：

- 參數：`utm_source=embed_tagnology`、`utm_id`（folderId）、`utm_content`（貼文 mediaId）、`utm_medium`、`utm_campaign`（內容牆名稱）、`utm_term`（來源頁網址）。
- SDK 沒有值的欄位保留參數、值留空（例如 `utm_content=`）。
- 非 http(s) 的網址（`tel:`、`intent:`）`trackingUrl` 為 `null`。
- `setLinkHandler` 照舊可用（收到原始網址），要拿 `trackingUrl` 請改用 `setLinkClickHandler`；兩者共用同一個 handler，以最後設定的為準。
- 完整規則：[點擊版位](#widget-點擊-callback給-app-端自訂事件追蹤)、[點擊商品連結](#取得連結的-trackingurlsetlinkclickhandler)。

## ⭐ 首頁／自訂頁置入（v1.0.13 新增）

> 與 iOS SDK 1.0.22 行為相同。首頁與自訂頁沒有固定版位：**位置由 App 自己決定**，用 folderId 指定要放哪一面內容牆（與網頁版在首頁貼 `<div class="embed-tagnology" id="{folderId}">` 相同）。首頁與自訂頁**不支援影音浮窗**。

**可執行範例（建議先跑一次）**：`demo` App 商品頁上方「前往首頁置入範例」，或直接開啟：

```bash
adb shell am start -n co.tagnology.embed.demo/.MainActivity --es startScreen home --ez nativeProductLinks true
```

首頁放了 3 面內容牆（精選動態、固定網格、櫥窗）與 1 個不支援的影音浮窗（只回 onError 204、不佔空間）；右上「追蹤紀錄」列出 App 收到的 onClick、商品連結 trackingUrl 與離開頁面事件；首頁底部可進入自訂頁。

**Demo 程式碼位置**（repo：<https://github.com/tagnologytw/embed-android-sdk>，`main` 分支）：

| 檔案 | 內容 |
|---|---|
| [`demo/src/main/java/co/tagnology/embed/demo/HomePageExample.kt`](https://github.com/tagnologytw/embed-android-sdk/blob/main/demo/src/main/java/co/tagnology/embed/demo/HomePageExample.kt) | 首頁與自訂頁置入範例：`initialize`、`EmbedWidgetView(folderId, ...)`、`notifyPageDidLeave()`、onError／onClick 與追蹤紀錄面板 |
| [`demo/src/main/java/co/tagnology/embed/demo/MainActivity.kt`](https://github.com/tagnologytw/embed-android-sdk/blob/main/demo/src/main/java/co/tagnology/embed/demo/MainActivity.kt) | `setLinkClickHandler`：商品連結 trackingUrl（`utm_medium=LINK`）與開啟原生商品頁 |
| [`demo/src/main/java/co/tagnology/embed/demo/EcommerceDemoPage.kt`](https://github.com/tagnologytw/embed-android-sdk/blob/main/demo/src/main/java/co/tagnology/embed/demo/EcommerceDemoPage.kt) | demo 入口：商品頁上方「前往首頁置入範例」按鈕 |

### 串接步驟

```kotlin
// 1. 進頁時初始化（與商品頁相同），pageUrl 用首頁或自訂頁網址
val error = EmbedAndroidSDK.initialize(
    pageUrl = "https://{shop}/",        // 自訂頁例：https://{shop}/page/{id}
    mid = mid,
    secret = secret,
    forceRefresh = true,
)

// 2. 初始化成功後，在版面中想放的位置放 EmbedWidgetView(folderId = ...)，一面牆一個，可放多個
if (error == null) {
    EmbedWidgetView(
        folderId = "1qx9bub1mmuh2qe3",
        pageUrl = "https://{shop}/",
        onError = { err ->
            // 內容牆不存在、沒有素材、是影音浮窗或頁面未初始化：view 高度為 0，不會留下空白
            // err.folderId / err.statusCode / err.message
        },
        onClick = { click ->
            // click.position == EmbedPosition.CUSTOMIZED
            // click.trackingUrl：目前頁面網址 + UTM（utm_medium=CUSTOMIZED）
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

// 3. 離開頁面時（與商品頁相同）
DisposableEffect(Unit) {
    onDispose { EmbedAndroidSDK.notifyPageDidLeave() }
}
```

參數（**全部必填**）：

- `folderId`：要顯示的內容牆，於 Tagnology 後台建立。限 1–40 個英數字、`-` 或 `_`。
- `pageUrl`：這個 view 所在的頁面，必須與 `initialize` 傳入的網址相同。
- `onError`：內容牆無法顯示時呼叫，`error.folderId` 為該 folderId（見下方錯誤碼）。
- `onClick`：內容牆被點擊時呼叫，給 App 做成效追蹤。

`modifier`、`onEvent`、`enableLightbox` 為選填，與 position 版本相同。

網址規則（`EmbedAndroidSDK.pageType(pageUrl)` 可查頁面類型）：

| 網址 | 頁面 ID | `EmbedPageType` |
|---|---|---|
| `/SalePage/Index/{id}` | `{id}` | `PRODUCT` |
| `/SalePageCategory/{id}` | `category_{id}` | `CATEGORY` |
| `/`、`/v2/official` | `home` | `HOME` |
| `/page/{id}` | `page_{id}` | `CUSTOM` |
| 其他路徑 | `page_{路徑以 _ 相連}` | `CUSTOM` |

### 錯誤碼（`EmbedWidgetView(folderId = ...)` 的 onError）

| statusCode | 意義 | App 建議處理 |
|---|---|---|
| 204 | 內容牆不存在、方案到期、沒有素材，或是影音浮窗（首頁／自訂頁不支援） | 不需處理（view 高度已為 0） |
| 408 | 查詢內容牆超過 10 秒 | 不需處理；下次進頁會重新查詢 |
| 422 | folderId 格式錯誤 | 檢查 folderId |
| 428 | 頁面尚未 `initialize`（或 `initialize` 失敗） | 先確認 `initialize` 回傳 null 再顯示 |
| 500 | 其他伺服器／網路錯誤 | 不需處理；下次進頁會重新查詢 |

### 數據追蹤（App 不需另外送事件）

| 事件 | 送出時機 | 內容 |
|---|---|---|
| `PAGE_VIEW` | 內容牆載入成功（每面牆每次進頁一次） | `folderIds`、`page`（首頁或自訂頁網址） |
| `EMBED_VIEW` | 內容牆進入畫面 | `folderId`、`embedLocation=CUSTOMIZED` |
| `DWELL_TIME` | 離開頁面（`notifyPageDidLeave()`），停留超過 5 秒 | 每面牆一筆 `dwellTime`、`widgetDwellTime` |
| 內容牆點擊 | `onClick` | `click.trackingUrl`：目前頁面網址 + UTM，`utm_medium=CUSTOMIZED` |
| 商品連結點擊 | `EmbedAndroidSDK.setLinkClickHandler` | `click.trackingUrl`：商品連結 + UTM，`utm_medium=LINK`，`position=CUSTOMIZED` |

- 換到下一頁 `initialize` 時，SDK 會先補送上一頁的 `DWELL_TIME`（每頁最多一次），App 晚一步呼叫 `notifyPageDidLeave()` 也不會重複送。
- 這些紀錄都帶 `channel: "app"`、`os: "android"`，Tagnology 後台可切分網站／App。Logcat 搜尋 `[EmbedAnalytics]` 可看到送出內容。

## 變更記錄

### v1.0.13（2026-12-14）

- 新增：首頁／自訂頁置入（與 iOS SDK 1.0.22 相同）。見 [首頁／自訂頁置入](#-首頁自訂頁置入v1013-新增)。
  - 新增 `EmbedWidgetView(folderId, pageUrl, onError, onClick)`（4 個參數皆必填）：App 自己決定位置放一面內容牆。SDK 以 `GET /widget/embedMedia?folderId=...&limit=1` 確認內容牆存在且有素材才顯示；不存在、沒有素材或是影音浮窗時高度為 0 並呼叫 `onError`（204）。
  - `initialize` 支援首頁（`/`、`/v2/official` → `home`）與自訂頁（`/page/{id}` → `page_{id}`、其他路徑 → `page_{路徑}`）網址，先前回 422。`initialize` 的呼叫方式不變。
  - 新增 `EmbedPageType` 與 `EmbedAndroidSDK.pageType(pageUrl)`。
  - 新增 `EmbedPosition.CUSTOMIZED`：folderId 置入的內容牆在 `onClick`、`setLinkClickHandler` 回報的 `position`，及 `EMBED_VIEW` 的 `embedLocation`。若 App 對 `EmbedPosition` 寫了沒有 `else` 的 `when`，需補上這個值。
  - `EmbedWidgetLoadError` 新增 `folderId`（folderId 版本的錯誤才有值）。
  - 數據追蹤：folderId 置入的內容牆送 `PAGE_VIEW`、`EMBED_VIEW`（`embedLocation=CUSTOMIZED`）、`DWELL_TIME`；`forceRefresh` 重新初始化同一頁時會補回已放置的內容牆。
- 改善：換到下一頁 `initialize` 時先補送上一頁的 `DWELL_TIME`（每頁最多一次、停留 5 秒以下不送），App 呼叫 `notifyPageDidLeave()` 的時機較晚也不會漏算。
- `demo`：新增首頁／自訂頁置入範例 `HomePageExample.kt`，含數據追蹤示範。
- 測試：`EmbedFolderPlacementTest`；`ExtractPageIdTest`、`EmbedAndroidSDKInitializeTest` 更新為新的網址規則。

### v1.0.12（2026-12-02）

- 數據追蹤帶來源裝置：SDK 送出的所有數據都會標記來自 Android App，Tagnology 後台的數據分析可切分網站／App。
  - 原生紀錄（`PAGE_VIEW`、`EMBED_VIEW`、`DWELL_TIME`）的 `info` 加上 `channel: "app"`、`os: "android"`。
  - 版位與 Lightbox 的 WebView 網址（`/display`、`/lightBox`）加上 `channel=app&os=android`，網頁送出的觀看、點擊、商品連結點擊等紀錄也會帶上同樣的來源。
  - App 端不需改程式。舊版 SDK 的數據會被算在網站。
- 測試：`EmbedAnalyticsTrackerTest`、`EmbedLogSourceUrlTest`。

### v1.0.11（2026-12-01）

- 修正：Lightbox 播放器右側出現間隙／白邊（91APP 12 月測試回報）。Lightbox 頁面的 `::-webkit-scrollbar { width: 5px }` 加上 `overflow-y: scroll`，讓 Android WebView 保留 5px 捲軸寬度，影片右側少了一截。SDK 改在 Lightbox 頁面隱藏捲軸，影片恢復滿版寬度（捲動不受影響）。
- 修正：偶發點開影片後一直轉圈、需重開 App 或重開播放器數次才恢復（91APP 12 月測試回報）。關閉 Lightbox 後頁面會重新載入，頁面送出的 `readyLB` 偶爾沒被收到；此時若在頁面載入完成 1 秒後才點影片，點擊的內容永遠不會送進頁面。`open()` 改為等不到 `readyLB` 時 1 秒後仍送出。
- 測試：`LightboxScrollbarTest`、`SharedLightboxTest`。

### v1.0.10（2026-11-26）

- ⭐ **新增 `trackingUrl`**（說明見 [點擊追蹤網址 trackingUrl](#-點擊追蹤網址-trackingurlv1010-新增)）
- `EmbedWidgetClick` 新增 `trackingUrl: String?`（預設 null，既有呼叫端不需改程式）：版位被點擊時，以與網頁版 91app script 相同的規則，在目前頁面網址（`EmbedWidgetView` 的 `pageUrl`）加上 UTM，例如 `https://{shop}/SalePage/Index/{id}?utm_source=embed_tagnology&utm_id=<folderId>&utm_content=<mediaId>&utm_medium=<嵌入位置>&utm_campaign=<內容牆名稱>&utm_term=<來源頁網址>`。
- 新增 `EmbedAndroidSDK.setLinkClickHandler`：與 `setLinkHandler` 相同，但 handler 收到 `EmbedLinkClick`，含被點擊的連結 `url`、SDK 組好完整 UTM 的 `trackingUrl`（以被點擊的商品連結為主，`utm_medium=LINK`），以及 `folderId`、`folderName`、`position`、`mediaId`、`pageUrl`。`setLinkHandler` 照舊可用、收到的網址不變；兩者共用同一個 handler，以最後設定的為準。
- SDK 沒有值的 UTM 欄位保留參數、值留空（例如 `utm_content=`）。
- 精選動態（Highlight）的點擊資料沒有 `mediaId`：`EmbedWidgetClick.mediaId`／`utm_content` 改用網頁預抓清單（`mediaList`）的第一則；網頁沒有預抓到時仍為空。
- 與 iOS SDK 1.0.19 行為相同。
- 測試：`EmbedTrackingUrlTest`。

### v1.0.9（2026-11-23）

- 新增錯誤碼 `APP_SDK_DISABLED`：商家在 Tagnology 後台尚未開通「App SDK」權限（預設關閉）時，`/widget/pageBundle` 回 HTTP 403 + `errorCode: "APP_SDK_DISABLED"`，`initialize` 會回傳 `statusCode = 403`、`errorCode = EmbedAndroidSDK.ERROR_CODE_APP_SDK_DISABLED` 的 `EmbedWidgetLoadError`。App 收到時**不要顯示任何版位、不要重試**。
  - `EmbedWidgetLoadError` 新增選填欄位 `errorCode: String?`（預設 null），既有呼叫端不需改程式。
  - 舊版 SDK（v1.0.8 以前）收到同樣回應時回報 `statusCode = 500`，一樣不會顯示版位。
  - 403 結果不寫入快取，後台開通後下次 `initialize` 即恢復顯示。
- 測試：`EmbedAndroidSDKInitializeTest`（403 + APP_SDK_DISABLED、其他 403 維持 500）。

### v1.0.8（2026-11-19）

- 新增 `EmbedAndroidSDK.setLinkHandler(EmbedLinkHandler?)`：使用者點擊版位或 Lightbox 內的商品卡等連結時，SDK 先把完整網址交給 App，App 回傳 `true` 代表已自行開啟（例如轉成 App 內的原生商品頁），SDK 就不開外部瀏覽器（91APP 回報商品在瀏覽器開啟後，收藏、加入購物車、登入狀態與 App 不同步）。
  - App 回傳 `true` 時，若 Lightbox 正開著，SDK 會自動關閉 Lightbox（重新載入讓影片停止），App 的原生頁不會被 Lightbox 蓋住。
  - App 回傳 `false`、handler 丟出例外，或未設定 handler：維持原本行為，交給外部 App（瀏覽器或對應 App）開啟。未呼叫 `setLinkHandler` 的整合不受影響。
  - 只有離開 `embed.tagnology.co` 的連結會交給 handler；版位與 Lightbox 自身的頁面不會。
  - 與 iOS SDK 1.0.17 的 `EmbedIOSSDK.setLinkHandler(_:)` 行為相同。
- 測試：`EmbedLinkHandlerTest`。

### v1.0.7（2026-11-05）

- `initialize` 新增讀取時間上限 `timeoutMs`（預設 `EmbedAndroidSDK.DEFAULT_INITIALIZE_TIMEOUT_MS` = 3000）：超過時間仍未取得頁面資料就回傳 `statusCode = 408`，App 不顯示版位即可（91APP 要求比照 App 內其他版位，API 超過 3 秒不顯示）。與 iOS SDK 的 `timeout` 相同。
  - 計時從呼叫 `initialize` 開始；即使連線卡住不回應，`initialize` 也會在時限到時回傳，背景請求隨後由連線逾時結束並丟棄結果。
  - 連線本身逾時（`SocketTimeoutException`）也改回報 `408`，原本是 `500`。
  - `timeoutMs` 傳 `0` 或負數代表不限時（連線逾時維持 10 秒）。逾時的頁面不會寫入快取，下次 `initialize` 會重新請求。
  - 只限制取得資料的時間；版位內容的網頁載入與繪製不在此限。
- 版位網頁（embed.tagnology.co）同步改善載入速度：精選動態點開即顯示、`/display` 少下載約 100 KB 的翻譯；Android WebView 原本就跨啟動保留快取，不需改 SDK。
- 宿主不需改程式，將依賴升級為 `v1.0.7` 即套用預設 3 秒上限；需要不同秒數再傳 `timeoutMs`。

### v1.0.6（2026-10-23）

客戶（91APP）以 OMOStore7（10/20 版 APK）回報，精選動態有兩個問題，與 iOS 1.0.14 修正的問題相同：
點開 Lightbox 時出現黑畫面，以及底部的貼文說明、商品連結被切掉。

- **黑畫面**：點擊後約 1.2 秒只有黑底、沒有任何載入指示。
  - 原因：每個 `EmbedWidgetView`（分類頁有 `ABOVE_FILTER` 加上 6 個 `FIXED_*` 版位）各自預載一份 Lightbox 頁面，
    進頁時最多 7 份同時載入，點擊時那一份常常還沒載完。
  - 修正：同一頁、同一個 window 的所有版位改為**共用一份預先載入的 Lightbox**，而且只有真的有內容牆的版位才會預載
    （`SharedLightbox`，與 Web 版預先建立隱藏的 Lightbox iframe、iOS 1.0.14 相同）。點擊後到頁面回報 `toggleLB open=true`
    之前，會在黑底上**先顯示原生的載入轉圈**，不再只有黑底。
  - 只有頁面自己送出 `toggleLB open=false` 才算乾淨關閉；用返回鍵、右上角原生關閉區關閉時會重新載入頁面，與 iOS 相同。
    否則頁面會保留上一則內容：關閉浮窗影音後再點精選動態，會開成前一支浮窗影片，影片也可能在背景繼續播放。
- **底部被切到**：Lightbox WebView 原本只避開狀態列。現在依 window 的系統列與瀏海 inset 留白，三鍵導覽與手勢導覽下，
  說明文字和商品卡片都完整顯示在導覽列上方。
- **影片載入時只看到轉圈**：影片載入遮罩原本的 z-index 是 2147483647，把限時動態的標題、X、進度條、說明文字和商品卡片
  全部蓋住。現在遮罩改接在 `<video>` 後面、z-index 0，只蓋影片本身。
- 測試：`SharedLightboxTest`、`MediaPlaceholderGuardTest`。已在模擬器以 91APP 分類頁範例（532417）與 demo 的
  RecyclerView 宿主實測：手勢導覽與三鍵導覽都測過，錄影未偵測到純黑畫面，依序開浮窗影音、返回、精選動態，內容都正確。
- 移除 GitHub Actions workflow，以免 GitHub 雲端 VM 的成本過高；改在本機執行 `scripts/test-local.sh`。
- 宿主不需改程式，只需將依賴升級為 `v1.0.6`。

### v1.0.5（2026-10-07）

客戶（91APP）回報：內容牆點擊事件設為「跳轉到 Instagram」時，點貼文後**整個 widget 被換成 IG 網頁**，接著顯示「Webpage not available」。

- 原因：embed 以 `window.open(IG 網址, "_blank")` 開 IG；widget WebView 未開 multiple windows，改在自己的主框架導頁，
  內容牆被 IG 頁面取代；IG 再轉成 `intent://` app link，一般 WebView 無法載入。原本只有 lightbox WebView 有攔外部連結。
- 修正：widget WebView 主框架要離開 `embed.tagnology.co`（其他網站、`intent://`、`line://`、`mailto:` 等）一律交給外部 App
  開啟，widget 不再被導走；embed iframe 內的子框架導頁不攔。`intent://` 改以 `Intent.parseUri` 解析並限定 browsable，
  目標 App 未安裝時改開 `browser_fallback_url`（與 lightbox 共用）。
- 測試：`WidgetExternalLinkTest`。模擬器以 91APP 分類頁範例實測，點擊「跳轉 IG」內容牆改由外部瀏覽器開啟、返回後 widget 完好。
- 宿主不需改程式，只需將依賴升級為 `v1.0.5`。

### v1.0.4（2026-09-23）

客戶（91APP）回報三個問題的修正，皆已在模擬器以 RecyclerView 宿主重現並驗證：

1. **Lightbox 被塞進商品列表的 cell 內**（點貼文後 IG 內容變成一小塊被裁切的 WebView、跟著列表捲動）
   - 原因：覆蓋層在 composition 當下用 `hostView.rootView` 找 DecorView；widget 位於 RecyclerView cell 的
     ComposeView 內、cell 進回收池後重新 compose 時 view 未掛在 window 上，`rootView` 變成 cell 本身。
   - 修正：`DeferredOverlayAttachment` 改為掛載當下才解析 root，host 未 attach 就等 `onViewAttachedToWindow`。
   - 測試：`DeferredOverlayAttachmentTest`（detachedHost_* 兩個回歸測試）。demo 新增「RecyclerView 宿主測試」頁可重現。
2. **篩選 / 排序按鈕點不到**
   - 原因：浮窗影音按 X 關閉後 embed 送 `resize {display:none}`，iframe 隱藏但原生 WebView 仍維持
     126x224dp 透明區塊，攔截底下所有觸控。
   - 修正：FloatingMedia 收到高度 ≤ 1 時原生 WebView 收成 1px，再顯示時恢復 224dp。
   - 測試：`FloatingMediaHeightTest`。
3. **影片載入時出現灰色播放鍵**（浮窗與 lightbox）
   - 原因：Chromium 對沒有 poster、尚無第一幀的 `<video>` 畫的預設圖，CSS 無法隱藏；原本的處理只注入
     lightbox，且未進入 iframe，浮窗完全沒被處理。
   - 修正：第一幀可用前把影片透明化並在容器上蓋黑底 + 轉圈 loading；腳本會掃描同源 iframe，注入
     內容牆 / 浮窗 / lightbox 三種 WebView；安全上限 30 秒。
   - 測試：`MediaPlaceholderGuardTest`。
   - 建議：embed 網頁端為影片補上 `poster` 縮圖，這是根本解。

其他：

- `example-project` 依賴升至 v1.0.4，並補上六個角落的浮窗掛載；可用 `useLocalSdk` 切換本機 SDK / JitPack。
- README 補充浮窗用法、收合行為、RecyclerView 宿主注意事項。

### v1.0.3（2026-09-01）

- 新增浮窗影音 FIXED_* 固定版位（對齊 iOS SDK）。
- Lightbox 覆蓋層的 DecorView 操作延後至 layout traversal 之外（修正 91APP 回報的 FrameLayout NPE）。

## JitPack 發版

本專案已加入 `jitpack.yml`，使用 JDK 17 建置 SDK module。

### 發版步驟（v1.0.13）

```bash
git checkout main
git pull --ff-only origin main
git tag v1.0.13
git push origin v1.0.13
```

到 JitPack 確認建置：

- `https://jitpack.io/#tagnologytw/embed-android-sdk/v1.0.13`

### 使用方式

```kotlin
// settings.gradle(.kts) / project repositories
maven { url = uri("https://jitpack.io") }
```

```kotlin
// app module dependency
implementation("com.github.tagnologytw:embed-android-sdk:v1.0.13")
```

## 使用方式（SDK）

- initialize 會呼叫：`POST {baseUrl}/widget/pageBundle`
- `timeoutMs`（預設 `EmbedAndroidSDK.DEFAULT_INITIALIZE_TIMEOUT_MS` = 3000）：取得頁面資料的時間上限，超過即回傳 `statusCode = 408`，請不要顯示版位；`0` 或負數代表不限時。

```kotlin
val error = EmbedAndroidSDK.initialize(
    pageUrl = "https://partnertest3.91app.com/SalePage/Index/8555569",
    mid = "41458",
    secret = "YOUR_PAYLOAD_SECRET_BASE64",
    forceRefresh = true,
    // timeoutMs = 3_000L, // 預設值，可省略
)
// error?.statusCode == 408：超過時間上限，不顯示版位
// error?.statusCode == 403 && error.errorCode == EmbedAndroidSDK.ERROR_CODE_APP_SDK_DISABLED：
//   商家未開通 App SDK，不顯示任何版位、不要重試

if (error == null) {
    EmbedWidgetView(
        pageUrl = "https://partnertest3.91app.com/SalePage/Index/8555569",
        position = EmbedAndroidSDK.BELOW_BUY_BUTTON,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        onError = { err ->
            // err.statusCode / err.message / err.position
            // 建議：204（該版位無資料）時隱藏區塊
        },
        onClick = { click ->
            // 官方建議：在此串接 GA / Firebase / 自家事件
            // click.folderId / click.folderName / click.position / click.mediaId / click.url / click.trackingUrl
        },
        onEvent = { event ->
            // event.type / event.payloadJson
            // 支援接收 iframe / lightbox postMessage 事件
        }
    )
}
```

若使用上述 `modifier` 寫法，請確認已引入：
`import androidx.compose.ui.Modifier`、`import androidx.compose.foundation.layout.fillMaxWidth`、`import androidx.compose.foundation.layout.padding`、`import androidx.compose.ui.unit.dp`。

## 錯誤碼對照（EmbedWidgetLoadError）

| statusCode | errorCode | 來源 | 事件／意義 | App 建議處理 |
|---|---|---|---|---|
| 204 | — | `EmbedWidgetView` onError | 該版位沒有內容牆（folderId 版本：內容牆不存在、沒有素材或是影音浮窗） | 隱藏該版位 |
| 403 | `APP_SDK_DISABLED` | `initialize` 回傳 | 商家未開通 App SDK 權限（Tagnology 後台「編輯權限」→ App SDK，預設關閉） | 不顯示任何版位、不要重試；請聯繫 Tagnology 開通 |
| 408 | — | `initialize` 回傳 | 超過 `timeoutMs` 未取得頁面資料 | 不顯示版位 |
| 422 | — | `initialize` 回傳 | `pageUrl` 無法解析或 `secret` 格式錯誤 | 檢查整合參數 |
| 428 | — | `EmbedWidgetView` onError | 尚未 `initialize`（或 `initialize` 失敗） | 先確認 `initialize` 回傳 null 再顯示版位 |
| 500 | — | `initialize` 回傳 | 其他伺服器／網路錯誤（含 secret 驗證失敗 401） | 不顯示版位 |

## Analytics 事件（對齊 iOS SDK）

SDK 會送出 `POST {baseUrl}/widget/log`，事件如下：

- `PAGE_VIEW`：`initialize` 成功且 `pageBundle` 非空時，單次 page session 送一次；`EmbedWidgetView(folderId = ...)` 的內容牆載入成功時，每面牆每次進頁送一次。
- `EMBED_VIEW`：widget 在 viewport 內可見比例達門檻後送出（同一 folderId 去重）。
- `DWELL_TIME`：離開頁面時計算並送出，包含 `dwellTime` 與 `widgetDwellTime`。

注意事項：

- `pageBundle` 為空且頁面沒有 `EmbedWidgetView(folderId = ...)` 時，會跳過 `PAGE_VIEW` / `EMBED_VIEW` / `DWELL_TIME`。
- `DWELL_TIME` 只會在停留時間大於 5000ms 時送出。
- 切換頁面時請額外呼叫 `notifyPageDidLeave`，確保停留時間正確結算。

```kotlin
override fun onPause() {
    super.onPause()
    EmbedAndroidSDK.notifyPageDidLeave()
}
```

若你使用 Compose Navigation，建議在頁面離開時呼叫：

```kotlin
DisposableEffect(Unit) {
    onDispose {
        EmbedAndroidSDK.notifyPageDidLeave()
    }
}
```

### Widget 點擊 Callback（給 App 端自訂事件追蹤）

`EmbedWidgetView` 支援 `onClick`，可讓 app 自行記錄 GA / Firebase / 自家追蹤：

```kotlin
EmbedWidgetView(
    pageUrl = pageUrl,
    position = EmbedAndroidSDK.BELOW_BUY_BUTTON,
    onClick = { click ->
        // click.folderId / click.folderName / click.position / click.mediaId / click.url
    }
)
```

欄位說明：

- `folderId`：內容牆 folder id。
- `folderName`：內容牆名稱。
- `position`：版位（`EmbedPosition`）。
- `mediaId`：被點擊素材 id（若 payload 無提供則為 `null`）。
- `url`：點擊對應網址（無值時回退為目前 pageUrl）。
- `trackingUrl`：目前頁面網址（`pageUrl`）加上與網頁版 91app script 點擊版位時相同的 UTM；`pageUrl` 不是 http(s) 時為 `null`。

| 參數 | 值 |
|---|---|
| `utm_source` | `embed_tagnology` |
| `utm_id` | `folderId` |
| `utm_content` | `mediaId`（精選動態用預抓清單的第一則；都沒有時留空） |
| `utm_medium` | 版位的 `embedLocation`（沒有時為 `CUSTOMIZED`） |
| `utm_campaign` | 內容牆名稱（沒有時為 `folderId`） |
| `utm_term` | 來源頁網址（`pageUrl` 去掉 query 與 `#`） |

- `pageUrl` 原有的其他 query 與 `#` 會保留；先前的 `embed_tagnology` UTM 會被這次點擊覆蓋。
- 若 `pageUrl` 已帶其他來源的 `utm_source`（例如 `facebook`），不覆蓋對方的 UTM，只把 `utm_content` 改成 `<原 utm_content>+embed_tagnology`（原本沒有則為 `embed_tagnology`）。
- 網址編碼與瀏覽器 `URLSearchParams` 相同（空白為 `+`，`+` 為 `%2B`）。

### 商品連結交給 App 開啟（`setLinkHandler`）

使用者點擊版位或 Lightbox 內的商品卡（或其他離開 `embed.tagnology.co` 的連結）時，預設以外部 App（瀏覽器或對應 App）開啟。App 若想改開自己的原生頁（例如商品頁），在 `Application.onCreate()` 設定一次 link handler：

```kotlin
// Kotlin
EmbedAndroidSDK.setLinkHandler { url ->
    // url 為完整網址，例如 https://{shop}/SalePage/Index/{id}?utm_source=embed_tagnology
    // App 能以原生頁開啟就導過去並回傳 true；否則回傳 false
    navigator.toNavigator(url)
}
```

```java
// Java
EmbedAndroidSDK.setLinkHandler(url -> navigator.toNavigator(url));
```

| handler 回傳 | SDK 行為 |
|---|---|
| `true` | 不開外部瀏覽器；若 Lightbox 正開著，SDK 會自動關閉（並重新載入讓影片停止），App 的原生頁不會被蓋住 |
| `false` / 丟出例外 | 與未設定相同，交給外部 App 開啟 |
| 未設定 / `setLinkHandler(null)` | 全部交給外部 App 開啟（v1.0.7 以前的行為） |

注意事項：

- handler 在主執行緒同步呼叫，請只做判斷並開始導頁（例如 `startActivity`、切換 Fragment），不要在裡面做耗時工作。
- 網址原封不動傳入（含 `utm_*` 等 query），解析方式由 App 決定；SDK 不針對特定電商平台判斷。
- 只有離開 `embed.tagnology.co` 的連結會交給 handler（商品頁、Instagram、`intent://`、`tel:`、`mailto:`、`line:` 等），版位與 Lightbox 自身的頁面不會。
- 點擊成效追蹤由版位網頁在開啟連結前送出，不受 handler 影響。

#### 取得連結的 trackingUrl（`setLinkClickHandler`）

App 若要用 UTM 追蹤商品連結點擊，改用 `setLinkClickHandler`。回傳值的意義與 `setLinkHandler` 相同；兩者共用同一個 handler，以最後設定的為準。

```kotlin
EmbedAndroidSDK.setLinkClickHandler { click ->
    // click.url          被點擊的連結（原封不動，與 setLinkHandler 收到的相同）
    // click.trackingUrl  被點擊的連結 + SDK 組好的完整 UTM；非 http(s) 連結（tel:、intent:）為 null
    // click.folderId / click.folderName / click.position / click.mediaId / click.pageUrl
    navigator.toNavigator(click.url)
}
```

`trackingUrl` 規則（與網頁版 `Helper.AddUTMParams` 相同）：

| 參數 | 值 |
|---|---|
| `utm_source` | `embed_tagnology` |
| `utm_content` | `mediaId` |
| `utm_medium` | `LINK` |
| `utm_id` | `folderId` |
| `utm_campaign` | 內容牆名稱 |
| `utm_term` | 來源頁網址（`pageUrl` 完整網址） |

- SDK 沒有值的欄位保留參數、值留空（例如 `utm_campaign=`）。
- 連結若已由網頁帶上 `utm_source=embed_tagnology`，沿用網頁的值（Lightbox 內可能已切換到別則貼文），SDK 只補上缺的欄位。
- 連結原有的其他來源 UTM 會被取代，與網頁版相同；其他 query 與 `#` 保留。

Demo App 有完整範例（`demo/.../NativeProductActivity.kt`：把 `SalePage/Index/{id}` 開成原生頁，其他網址回傳 `false`）。預設不啟用，以下列指令啟動 demo 即可試用：

```bash
adb shell am start -n co.tagnology.embed.demo/.MainActivity --ez nativeProductLinks true
```

進入首頁浮窗影音 → 開啟 Lightbox → 點下方商品卡，會關閉 Lightbox 並開啟「原生商品頁」；不帶參數啟動時維持開外部瀏覽器。

### Lightbox（Fullscreen）

- `EmbedWidgetView` 預設 `enableLightbox = true`
- 當 iframe 事件符合 lightbox 展開條件（例如 `eventType=click` / `position=fixed`）時，SDK 會開啟 `https://embed.tagnology.co/lightBox?page=...`
- 事件會透過 `onEvent` 回傳，並在主 widget 與 lightbox 之間橋接 message
- 同一頁、同一個 Activity 的所有版位共用一份 Lightbox；第一個有內容牆的版位出現時就會預載
- Lightbox 內容會避開狀態列、導覽列與瀏海；頁面顯示內容前會先顯示載入轉圈
- Lightbox 內點商品卡等外部連結時，先交給 App 的 link handler（有設定時），未處理再交給外部 App 開啟；App 處理後 SDK 會關閉 Lightbox

## WebView 安全設定與行為說明

以下為 SDK 目前在 `EmbedWidgetView` / Lightbox WebView 的實際設定：

### 1) JavaScript 與 Bridge

- `javaScriptEnabled = true`
- 透過 `addJavascriptInterface` 註冊兩個 bridge：
  - `tagnologyResize`：回報高度（`postHeight`）
  - `tagnologyEvent`：回報事件（`postEvent` / `postMessage`）
- Bridge method 均有 `@JavascriptInterface` 註記，且僅開放 SDK 需要的最小方法集合。

### 2) Mixed Content

- `mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE`
- 目的：提升第三方嵌入內容在不同來源下的相容性。
- 建議：正式環境仍以 HTTPS 資源為主，避免載入不必要的 HTTP 內容。

### 3) Cookie 與 User-Agent（UA）

- SDK 目前「不主動覆寫」WebView User-Agent。
- SDK 目前「不主動寫入/清除」Cookie，沿用系統 WebView 與 App 全域 `CookieManager` 行為。
- 若 App 有全域修改 UA 或 Cookie policy，SDK WebView 會受同一套全域設定影響。

### 4) 其他相關設定

- `domStorageEnabled = true`
- `loadsImagesAutomatically = true`
- Widget WebView：`mediaPlaybackRequiresUserGesture = true`
- Lightbox WebView：`mediaPlaybackRequiresUserGesture = false`（支援全螢幕互動場景）

### 5) App 端整合建議

1. 若有資安規範，請將 `embed.tagnology.co` 納入允許清單並優先使用 HTTPS。
2. 避免在 App 全域注入過度寬鬆的 WebView 設定（例如任意放寬 Cookie/UA 政策）。
3. 發生 WebView 相容性問題時，優先檢查 App 是否覆寫全域 WebView/Cookie/UA 設定。

### 6) 建議安全基線（App 端可再強化）

以下保留最重要 4 項，且目前專案已實作：

1. 關閉檔案/內容存取：
   - `allowFileAccess = false`
   - `allowContentAccess = false`
   - `allowFileAccessFromFileURLs = false`
   - `allowUniversalAccessFromFileURLs = false`
2. 啟用 Safe Browsing（API 26+）：
   - `safeBrowsingEnabled = true`
3. WebView 偵錯採 build type 控制：
   - `WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`（demo 已實作）
4. 禁用明文流量：
   - `android:usesCleartextTraffic="false"`（demo 已實作）

## Demo 版位位置

`demo` 內 `EcommerceDemoPage.kt` 已按需求嵌入：

1. `加入購物車下方` -> `BELOW_BUY_BUTTON`
2. `詳細資訊上方` -> `BELOW_MAIN_PRODUCT_INFO`
3. `相關推薦上方` -> `ABOVE_RECOMMENDATION`
4. `分類頁過濾器上方` -> `ABOVE_FILTER`

首頁／自訂頁（App 自己決定位置，`EmbedWidgetView(folderId = ...)`）見 `HomePageExample.kt`。

## 浮窗影音（FloatingMedia）

浮窗影音不屬於 `embedLocation` 版位，pageBundle 以 `layout=FloatingMedia` + `floatingMediaPosition`
（BottomRight / TopLeft …）描述。App 端必須自行在全頁 `Box` 上以 `FIXED_*` 版位掛 `EmbedWidgetView`，
沒有對應角落的浮窗時 `onError` 會收到 204，請自動隱藏。範例見 `demo` 的 `FloatingMediaOverlays`
與 `example-project` 的 `MainActivity`。

- 對應版位：`FIXED_TOP_LEFT` / `FIXED_TOP_RIGHT` / `FIXED_CENTER_LEFT` / `FIXED_CENTER_RIGHT` / `FIXED_BOTTOM_LEFT` / `FIXED_BOTTOM_RIGHT`
- 建議尺寸：126 x 224 dp
- 需 SDK v1.0.3 以上（收合行為需 v1.0.4）
- 使用者按浮窗的 X 關閉後，embed 會送 `resize {display:none}`，SDK 會把原生 WebView 收成 1px，
  避免透明的 126x224dp 區塊繼續攔截底下 App 元件（例如篩選列）的點擊；embed 再顯示時會自動恢復 224dp。

## Lightbox 與 RecyclerView / ComposeView 宿主

Lightbox 覆蓋層會掛在 Activity 的 DecorView 上。若 `EmbedWidgetView` 放在 RecyclerView cell 內的 ComposeView，
cell 進入回收池後仍可能重新 compose；SDK 會等 view 重新 attach 到 window 後才掛覆蓋層，避免覆蓋層落在 cell 內。
`demo` 的「RecyclerView 宿主測試」頁可重現與驗證此情境。

## 本地測試

已移除 GitHub Actions workflow，以免 GitHub 雲端 VM 的成本過高。發 PR 前請在本機執行：

```bash
scripts/test-local.sh
```

這支 script 會編譯 SDK 與 demo，並執行 SDK 單元測試；另外還要在模擬器實際操作版位與 Lightbox。

## 備註

- Demo 商品頁預設連真實後端（`useMockData = false`），可切回 mock pageBundle 驗證版位畫面。
