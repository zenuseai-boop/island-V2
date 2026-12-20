package com.apex.island

import android.content.Context
import android.content.SharedPreferences

/** All user settings. Defaults mirror preview/index.html */
object S {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.applicationContext.getSharedPreferences("island", Context.MODE_PRIVATE)
    }

    fun int(k: String, d: Int) = sp.getInt(k, d)
    fun put(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    fun bool(k: String, d: Boolean = true) = sp.getBoolean(k, d)
    fun put(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()

    val x get() = int("x", 0)          // dp, horizontal offset
    val y get() = int("y", 8)          // dp, distance from top
    val cw get() = int("cw", 156)      // compact width dp
    val ch get() = int("ch", 34)       // compact height dp
    val cr get() = int("cr", 24)       // unified corner radius dp (every island shape)
    val ew get() = int("ew", 298)      // expanded notification width dp
    val kw get() = int("kw", 300)      // clipboard drawer width dp
    val secs get() = int("secs", 4)    // display time
    val stiffness get() = floatArrayOf(150f, 250f, 400f, 650f, 1000f)[int("speed", 2).coerceIn(0, 4)]
    val damping get() = floatArrayOf(1f, 0.8f, 0.65f, 0.5f, 0.38f)[int("bounce", 2).coerceIn(0, 4)]
}
