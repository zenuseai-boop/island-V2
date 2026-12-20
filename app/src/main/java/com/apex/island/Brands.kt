package com.apex.island

/** Apps that get a coloured badge + glyph on the expanded island. */
object Brands {
    data class Brand(val key: String, val bg: Int, val dot: Int, val glyph: Int, val pref: String)

    val TG = Brand("Telegram", 0xFF2AABEE.toInt(), 0xFF3B82F6.toInt(), R.drawable.ic_telegram, "tg")
    val VB = Brand("Viber", 0xFF7360F2.toInt(), 0xFFA855F7.toInt(), R.drawable.ic_viber, "vb")
    val TT = Brand("TikTok", 0xFFFE2C55.toInt(), 0xFFFE2C55.toInt(), R.drawable.ic_tiktok, "tt")

    val byPkg = mapOf(
        "org.telegram.messenger" to TG, "org.telegram.messenger.web" to TG, "org.telegram.messenger.beta" to TG,
        "com.viber.voip" to VB,
        "com.zhiliaoapp.musically" to TT, "com.ss.android.ugc.trill" to TT
    )
}
