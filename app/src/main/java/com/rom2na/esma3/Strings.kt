package com.rom2na.esma3

import androidx.compose.runtime.mutableStateOf

/// لغة الواجهة: عربي أو إنجليزي. التغيير بيأثر فورًا على كل الشاشات.
object Lang {
    val code = mutableStateOf("ar")
    fun set(c: String) {
        code.value = if (c == "en") "en" else "ar"
    }
    fun isAr(): Boolean = code.value == "ar"
}

fun t(ar: String, en: String): String = if (Lang.isAr()) ar else en
