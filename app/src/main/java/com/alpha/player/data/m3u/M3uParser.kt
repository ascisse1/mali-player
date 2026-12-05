package com.alpha.player.data.m3u

import com.alpha.player.data.db.StreamType
import java.io.BufferedReader

data class M3uEntry(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String,
    val tvgId: String?,
    val type: Int,
)

/**
 * Analyse ligne par ligne d'une liste M3U / M3U8 étendue. Mémoire constante :
 * chaque entrée est transmise à [onEntry] dès qu'elle est complète.
 */
object M3uParser {
    private val attr = Regex("([\\w-]+)=\"([^\"]*)\"")
    private val vodExt = setOf("mp4", "mkv", "avi", "mov", "flv", "wmv", "mpg", "mpeg", "webm", "m4v")

    fun parse(reader: BufferedReader, onEntry: (M3uEntry) -> Unit): Int {
        var count = 0
        var name: String? = null
        var logo: String? = null
        var group: String? = null
        var tvgId: String? = null
        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = displayName(line).ifBlank { attrs["tvg-name"].orEmpty() }
                    logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                    group = attrs["group-title"]?.takeIf { it.isNotBlank() }
                    tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                }
                line.startsWith("#EXTGRP:", true) -> if (group == null) group = line.substring(8).trim().takeIf { it.isNotEmpty() }
                line.startsWith("#") -> Unit
                else -> {
                    val n = name
                    if (n != null && isPlayableUrl(line)) {
                        onEntry(M3uEntry(n.ifBlank { line.substringAfterLast('/') }, line, logo, group.orEmpty(), tvgId, inferType(line)))
                        count++
                    }
                    name = null; logo = null; group = null; tvgId = null
                }
            }
        }
        return count
    }

    /** Le nom affiché suit la première virgule située hors guillemets. */
    internal fun displayName(extinf: String): String {
        var quoted = false
        for (i in extinf.indices) {
            when (extinf[i]) {
                '"' -> quoted = !quoted
                ',' -> if (!quoted) return extinf.substring(i + 1).trim()
            }
        }
        return ""
    }

    private fun isPlayableUrl(s: String) =
        s.startsWith("http://", true) || s.startsWith("https://", true)

    internal fun inferType(url: String): Int {
        val path = url.substringBefore('?').lowercase()
        if (path.contains("/movie/") || path.contains("/series/")) return StreamType.VOD
        val ext = path.substringAfterLast('/').substringAfterLast('.', "")
        return if (ext in vodExt) StreamType.VOD else StreamType.LIVE
    }
}
