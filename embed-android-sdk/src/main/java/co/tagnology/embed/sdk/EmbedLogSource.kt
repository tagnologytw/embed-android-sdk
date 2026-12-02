package co.tagnology.embed.sdk

/**
 * Marks analytics as coming from the Android app so the dashboard can split web and app data.
 *
 * - Native logs ([EmbedAnalyticsTracker]) put [CHANNEL] and [OS] into `info`.
 * - The /display and /lightBox WebViews get [QUERY] in their URL; the web page reads it and adds
 *   the same two fields to the logs it sends (views, clicks, link clicks).
 *
 * [QUERY] must come before `page=`: the page URL is appended unencoded, so anything after it is
 * read as part of the page.
 */
internal object EmbedLogSource {
    const val CHANNEL = "app"
    const val OS = "android"
    const val QUERY = "channel=$CHANNEL&os=$OS"
}
