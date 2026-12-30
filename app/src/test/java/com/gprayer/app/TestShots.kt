package com.gprayer.app

import java.io.File

/**
 * مكان صور التستات.
 *
 * كان مكتوب في كل تست `"/downloads/..."` — وده مجلد المطوّر، مش موجود على رانر الـCI،
 * فكل تست بيرسم صورة كان بيفشل بـ`FileNotFoundException` قبل ما يقيس أي حاجة.
 */
object TestShots {

    private val dir: File by lazy {
        File(System.getProperty("java.io.tmpdir") ?: "/tmp", "gprayer-shots").apply { mkdirs() }
    }

    /** مسار كامل لصورة، والمجلد اللي فوقها موجود دايمًا. */
    fun path(name: String): String {
        val file = File(dir, name)
        file.parentFile?.mkdirs()
        return file.absolutePath
    }
}
