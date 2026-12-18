package com.venice.fakelag

import android.content.Context
import com.venice.fakelag.net.Engine

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("fl", Context.MODE_PRIVATE)

    fun mode(c: Context) = runCatching {
        Engine.Mode.valueOf(sp(c).getString("mode", "FREEZE")!!)
    }.getOrDefault(Engine.Mode.FREEZE)

    fun setMode(c: Context, m: Engine.Mode) =
        sp(c).edit().putString("mode", m.name).apply()

    fun dir(c: Context) = runCatching {
        Engine.Dir.valueOf(sp(c).getString("dir", "BOTH")!!)
    }.getOrDefault(Engine.Dir.BOTH)

    fun setDir(c: Context, d: Engine.Dir) =
        sp(c).edit().putString("dir", d.name).apply()

    fun duration(c: Context) = sp(c).getInt("dur", 3000)
    fun setDuration(c: Context, v: Int) = sp(c).edit().putInt("dur", v).apply()

    fun delay(c: Context) = sp(c).getInt("delay", 300)
    fun setDelay(c: Context, v: Int) = sp(c).edit().putInt("delay", v).apply()

    fun loss(c: Context) = sp(c).getInt("loss", 20)
    fun setLoss(c: Context, v: Int) = sp(c).edit().putInt("loss", v).apply()
}

object Packages {
    val TARGETS = listOf(
        "com.dts.freefireth",   // Free Fire
        "com.dts.freefiremax"   // Free Fire MAX
    )
}
