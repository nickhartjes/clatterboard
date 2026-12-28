package io.github.nickhartjes.clatterboard.update

import org.json.JSONObject

/** A published version, as described by the GitHub releases API. */
data class Release(val version: String, val apkUrl: String, val sha256: String?) {
    companion object {
        fun parse(json: String): Release? {
            val root = JSONObject(json)
            val assets = root.optJSONArray("assets") ?: return null
            val apk = (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
            return Release(
                version = root.getString("tag_name").removePrefix("v"),
                apkUrl = apk.getString("browser_download_url"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }

        /** Compares dotted version numbers, so 1.10 is newer than 1.9 and equal to 1.10.0. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val d = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
