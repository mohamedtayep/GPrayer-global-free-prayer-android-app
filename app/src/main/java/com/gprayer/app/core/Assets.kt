package com.gprayer.app.core

import android.content.Context
import org.tukaani.xz.XZInputStream

/** Reads the bundled tables. They are XZ-compressed to keep the APK small. */
object Assets {

    fun text(context: Context, name: String): String =
        context.assets.open("content/$name").bufferedReader().use { it.readText() }

    fun unxz(context: Context, name: String): String =
        XZInputStream(context.assets.open("content/$name")).use {
            it.readBytes().toString(Charsets.UTF_8)
        }
}
