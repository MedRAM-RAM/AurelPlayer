package com.medram.aurelplayer.update

import org.json.JSONArray

/** A published build of the app with the APK for this phone's processor. [code] is -1 for releases made before 2.0.0. */
data class Release(
    val code: Int,
    val name: String,
    val notes: String,
    val apkUrl: String,
    val shaUrl: String?,
    val size: Long,
    val beta: Boolean,
    val published: String,
)

/** The newest stable release and the newest beta (pre-release) build on GitHub. */
data class ReleaseList(val stable: Release?, val beta: Release?) {
    /** What the app follows: the stable release, or a newer beta build while the beta switch is on. */
    fun pick(betaEnabled: Boolean): Release? =
        if (betaEnabled && beta != null && (stable == null || beta.published > stable.published)) beta else stable
}

object Versions {
    /** True when [remote] ("v1.7.0", "1.10") is a later version than [local] ("1.6.0"). */
    fun newer(remote: String, local: String): Boolean {
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").substringBefore('-').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    /** The APK in [names] built for the first of [abis] it has one for. */
    fun pickApk(names: List<String>, abis: List<String>): String? =
        abis.firstNotNullOfOrNull { abi -> names.firstOrNull { it.endsWith("-$abi.apk") } }

    /** Updates compare the build number; releases that carry none fall back to the version name. */
    fun isUpdate(r: Release, code: Int, name: String): Boolean =
        if (r.code > 0) r.code > code else newer(r.name, name)
}

object Releases {
    private val CODE_LINE = Regex("""^\s*versionCode\s*[:=]\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)

    /** The build number CI writes into the release text ("versionCode: 15"), or -1. */
    fun codeOf(body: String): Int =
        body.lineSequence().firstNotNullOfOrNull { CODE_LINE.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: -1

    /** The release text without the machine lines. */
    fun cleanNotes(body: String): String =
        body.lineSequence().filterNot { CODE_LINE.matches(it) || it.trim().lowercase().startsWith("sha256") }
            .joinToString("\n").trim()

    /** "build-42-2.0.1" and "v2.0.1" are both version 2.0.1. */
    fun nameOf(tag: String): String = tag.replaceFirst(Regex("^build-\\d+-"), "").removePrefix("v")

    /** Reads GitHub's release list (newest first) into the newest stable and beta build for [abis]. */
    fun parse(json: String, abis: List<String>): ReleaseList {
        val arr = JSONArray(json)
        var stable: Release? = null
        var beta: Release? = null
        for (i in 0 until arr.length()) {
            val rel = arr.getJSONObject(i)
            if (rel.optBoolean("draft")) continue
            val pre = rel.optBoolean("prerelease")
            if (pre && beta != null || !pre && stable != null) continue
            val assets = rel.optJSONArray("assets") ?: continue
            val byName = (0 until assets.length()).associate { j ->
                val a = assets.getJSONObject(j)
                a.getString("name") to (a.getString("browser_download_url") to a.optLong("size"))
            }
            val apk = Versions.pickApk(byName.keys.toList(), abis) ?: continue
            val (url, size) = byName.getValue(apk)
            val body = rel.optString("body")
            val r = Release(
                code = codeOf(body),
                name = nameOf(rel.optString("tag_name")),
                notes = cleanNotes(body),
                apkUrl = url,
                shaUrl = byName["$apk.sha256"]?.first,
                size = size,
                beta = pre,
                published = rel.optString("published_at"),
            )
            if (pre) beta = r else stable = r
            if (stable != null && beta != null) break
        }
        return ReleaseList(stable, beta)
    }
}
