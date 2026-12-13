package dev.adi.wlandroid.core.oui

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

data class OuiEntry(
    val prefixHex: String,
    val formattedPrefix: String,
    val vendor: String
)

class OuiLookupEngine(private val context: Context) {
    private val prefixMap: Map<String, String> by lazy { loadFromAssets() }

    private fun loadFromAssets(): Map<String, String> {
        val map = LinkedHashMap<String, String>(42000)
        runCatching {
            context.assets.open("oui_prefixes.txt").use { stream ->
                BufferedReader(InputStreamReader(stream), 32 * 1024).useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.isNotEmpty() && !line.startsWith("#")) {
                            val sep = line.indexOf('|')
                            if (sep >= 6) {
                                val hex = line.substring(0, sep)
                                    .replace(":", "")
                                    .replace("-", "")
                                    .replace(" ", "")
                                    .uppercase()
                                val vendor = line.substring(sep + 1).trim()
                                if (hex.length >= 6 && vendor.isNotEmpty()) {
                                    map[hex.substring(0, 6)] = vendor
                                }
                            }
                        }
                    }
                }
            }
        }
        return map
    }

    fun preload() {
        prefixMap.size
    }

    fun totalPrefixCount(): Int = prefixMap.size

    fun lookupVendor(macOrPrefix: String?): String? {
        if (macOrPrefix.isNullOrBlank()) return null
        val clean = macOrPrefix.replace(":", "")
            .replace("-", "")
            .replace(".", "")
            .replace(" ", "")
            .uppercase()
        if (clean.length < 6) return null
        return prefixMap[clean.substring(0, 6)]
    }

    fun search(query: String): List<OuiEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return emptyList()
        }
        val cleanHex = trimmed
            .replace(":", "")
            .replace("-", "")
            .replace(".", "")
            .replace(" ", "")
            .uppercase()
        val isHexLike = cleanHex.isNotEmpty() && cleanHex.all { it in '0'..'9' || it in 'A'..'F' }
        val lower = trimmed.lowercase()

        if (isHexLike && cleanHex.length >= 6) {
            val targetPrefix = cleanHex.substring(0, 6)
            val exact = prefixMap[targetPrefix]
            if (exact != null) {
                return listOf(OuiEntry(targetPrefix, formatHexPrefix(targetPrefix), exact))
            }
        }

        val matches = ArrayList<OuiEntry>(100)
        for ((hex, vendor) in prefixMap) {
            val hexMatch = isHexLike && (if (cleanHex.length >= 6) hex == cleanHex.substring(0, 6) else hex.startsWith(cleanHex))
            val vendorMatch = vendor.lowercase().contains(lower)
            if (hexMatch || vendorMatch) {
                matches.add(OuiEntry(hex, formatHexPrefix(hex), vendor))
                if (matches.size >= 150) break
            }
        }
        return matches
    }

    private fun formatHexPrefix(hex: String): String =
        "${hex.substring(0, 2)}:${hex.substring(2, 4)}:${hex.substring(4, 6)}"
}
