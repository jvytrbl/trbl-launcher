package de.mm20.launcher2.ktx

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import org.json.JSONObject

fun jsonObjectOf(vararg pairs: Pair<String, Any?>): JSONObject {
    val json = JSONObject()
    for ((k, v) in pairs) {
        when (v) {
            is Float -> json.put(k, v.toDouble())
            is Double -> json.put(k, v)
            is Int -> json.put(k, v)
            is Long -> json.put(k, v)
            is Boolean -> json.put(k, v)
            is String -> json.put(k, v)
            else -> json.put(k, v)
        }
    }
    return json
}

@ChecksSdkIntAtLeast(parameter = 0)
fun isAtLeastApiLevel(apiLevel: Int): Boolean {
    return Build.VERSION.SDK_INT >= apiLevel
}

fun isAtLeastFullApiLevel(apiLevel: Int): Boolean {
    // Only there since Android 16; the last five digits are the minor version
    val full = if (Build.VERSION.SDK_INT >= 36) Build.VERSION.SDK_INT_FULL else Build.VERSION.SDK_INT * 100_000
    return full >= apiLevel
}

inline fun <reified T> Any?.castTo(): T {
    @Suppress("UNCHECKED_CAST")
    return this as T
}

inline fun <reified T> Any?.castToOrNull(): T? {
    @Suppress("UNCHECKED_CAST")
    return this as? T
}