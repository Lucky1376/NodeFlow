package com.nodeflow.vpn.data

import kotlinx.serialization.Serializable
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private const val REPOSITORY = "Lucky1376/NodeFlow"

@Serializable
internal data class Release(
    val tag_name: String, val draft: Boolean, val prerelease: Boolean,
    val assets: List<Asset> = emptyList(),
) {
    val page get() = "https://github.com/$REPOSITORY/releases/tag/$tag_name"
    val hasApk get() = assets.any { it.name.endsWith(".apk", ignoreCase = true) }
    fun newerThan(installed: String) = checkNotNull(version(tag_name)) > checkNotNull(version(installed))
}

@Serializable
internal data class Asset(val name: String)

private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
}

private fun version(text: String): Version? {
    val parts = Regex("""v?(\d{1,9})\.(\d{1,9})\.(\d{1,9})""").matchEntire(text)?.groupValues ?: return null
    return Version(parts[1].toInt(), parts[2].toInt(), parts[3].toInt())
}

internal fun latestRelease(response: String) =
    networkJson.decodeFromString<List<Release>>(response)
        .filter { !it.draft && !it.prerelease && version(it.tag_name) != null }
        .maxByOrNull { version(it.tag_name)!! }

internal fun checkRelease(installed: String): Release? {
    val url = URL("https://api.github.com/repos/$REPOSITORY/releases?per_page=30")
    val connection = url.openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 12_000
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "NodeFlow/$installed")
        when (connection.responseCode) {
            200 -> latestRelease(connection.inputStream.readResponse())
            403, 429 -> throw NodeError("GitHub ограничил число запросов. Повторите позже.")
            else -> throw NodeError("GitHub не ответил на запрос обновлений. Попробуйте позже.")
        }
    } finally {
        connection.disconnect()
    }
}
