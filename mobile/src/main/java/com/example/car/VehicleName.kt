package com.yohuadan.bj40launcher

import android.content.Context
import android.os.Build
import android.provider.Settings

private val bjModel = Regex(
    """^(?:北京汽车|北京越野|北京|BAIC)?[ -]*BJ[ -]?(20|30|40|60|80|90)(?:[ -]*(荣耀版|城市猎人版|刀锋英雄版|环塔冠军版|PLUS|L))?$""",
    RegexOption.IGNORE_CASE
)

internal fun detectVehicleName(vararg sources: String?): String? {
    for (source in sources) {
        val match = bjModel.matchEntire(source?.trim() ?: continue) ?: continue
        val trim = match.groupValues[2]
        return "BJ" + match.groupValues[1] + if (trim.isBlank()) "" else " $trim"
    }
    return null
}

internal fun readVehicleName(context: Context): String? {
    val resolver = context.contentResolver
    return detectVehicleName(
        Build.MODEL,
        runCatching { Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME) }.getOrNull(),
        runCatching { Settings.Secure.getString(resolver, "bluetooth_name") }.getOrNull()
    )
}

internal fun CabinOptions.vehicleLabel(detected: String?, fallback: String): String =
    if (autoName) detected ?: fallback else customName.trim().ifEmpty { fallback }
