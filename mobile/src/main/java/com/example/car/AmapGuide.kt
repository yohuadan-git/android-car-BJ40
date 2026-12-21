package com.yohuadan.bj40launcher

internal const val GUIDE_TIMEOUT_MS = 12_000L

internal data class AmapGuide(
    val mode: Int,
    val icon: Int?,
    val segment: String,
    val current: String,
    val next: String,
    val remaining: String,
    val time: String,
    val eta: String,
    val receivedAt: Long
) {
    fun fresh(now: Long) = now - receivedAt in 0 until GUIDE_TIMEOUT_MS
}

internal fun interface GuideFields {
    fun get(key: String): Any?
}

internal fun GuideFields.text(key: String): String =
    (get(key) as? String)?.take(80)?.filterNot { it.isISOControl() || it in '\u202a'..'\u202e' }
        ?.trim().orEmpty()

internal fun GuideFields.number(key: String): Int? = when (val value = get(key)) {
    is Int -> value
    is Long -> value.takeIf { it in 0..Int.MAX_VALUE }?.toInt()
    is String -> value.take(16).trim().toIntOrNull()
    else -> null
}?.takeIf { it >= 0 }

internal fun parseGuide(fields: GuideFields, now: Long): AmapGuide? = with(fields) {
    val mode = number("TYPE") ?: if (get("TYPE") == null) 0 else return null
    if (mode !in 0..1) return null
    val segment = number("SEG_REMAIN_DIS")
    val segmentText = text("SEG_REMAIN_DIS_AUTO")
    val next = text("NEXT_ROAD_NAME")
    val icon = number("ICON")?.takeIf { it > 0 } ?: number("NEW_ICON")?.takeIf { it > 0 }
    if (segment == null && segmentText.isBlank()) return null
    if (icon == null && next.isBlank()) return null
    val remaining = number("ROUTE_REMAIN_DIS")
    val seconds = number("ROUTE_REMAIN_TIME")
    if (remaining == 0 && segment == 0) return null
    AmapGuide(
        mode, icon, segment?.toString() ?: segmentText, text("CUR_ROAD_NAME"), next,
        remaining?.toString() ?: text("ROUTE_REMAIN_DIS_AUTO"),
        seconds?.toString() ?: text("ROUTE_REMAIN_TIME_AUTO"), text("ETA_TEXT"), now
    )
}

internal fun guideTurn(icon: Int?): Int = when (icon) {
    2 -> R.string.nav_left
    3 -> R.string.nav_right
    4 -> R.string.nav_forward_left
    5 -> R.string.nav_forward_right
    8 -> R.string.nav_uturn
    9 -> R.string.nav_straight
    10 -> R.string.nav_waypoint
    11 -> R.string.nav_ramp_in
    12 -> R.string.nav_ramp_out
    15 -> R.string.nav_destination
    else -> R.string.nav_follow
}
