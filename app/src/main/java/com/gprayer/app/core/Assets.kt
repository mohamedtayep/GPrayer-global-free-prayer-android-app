package com.gprayer.app.core

import android.content.Context
import org.tukaani.xz.XZInputStream
import java.io.InputStreamReader

/** Reads the bundled tables. They are XZ-compressed to keep the APK small. */
object Assets {

    fun text(context: Context, name: String): String =
        context.assets.open("content/$name").bufferedReader().use { it.readText() }

    /**
     * بند «كراش الحديث» (٣١ ديسمبر): الملفات كانت مضغوطة بقاموس ٦٤ ميجا، والفك كان بيقرأ
     * كل البايتات في مصفوفة واحدة. الاتنين كانوا بيخلّوا فتح كتاب حديث يقع على التليفون:
     * القاموس لوحده بيطلب ذاكرة أكبر من اللي التطبيق بياخدها.
     * - الملفات اتعاد ضغطها بقاموس ٨ ميجا (نفس النص بالحرف، حجم أقل في الذاكرة).
     * - والقراءة بقت متدفّقة: XZInputStream ← InputStreamReader، فالنص بيتقرا سطر ورا سطر
     *   من غير ما الكتاب كله يتجمّع في الذاكرة قبل ما يبدأ.
     */
    fun unxz(context: Context, name: String): String =
        openXz(context, name).use { it.readText() }

    /** نفس القراءة المتدفّقة، لمن يريد قراءة سطر بسطر بدل تجميع النص كله. */
    fun openXz(context: Context, name: String): java.io.BufferedReader =
        java.io.BufferedReader(
            InputStreamReader(XZInputStream(context.assets.open("content/$name")), Charsets.UTF_8),
            1 shl 16
        )
}
