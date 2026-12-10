package jp.linkserver.nittcsc.logic

import java.net.IDN
import java.net.URI

/** Keeps the original query and fragment, including percent escapes. */
internal fun validSubmissionUrl(input: String?): String? {
    val value = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
    val authority = uri.rawAuthority ?: return null
    val server = runCatching {
        if (uri.host != null) uri.parseServerAuthority() else {
            val userInfo = authority.substringBeforeLast('@', "")
            val hostAndPort = authority.substringAfterLast('@')
            val host = hostAndPort.substringBefore(':')
            val ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)
            val prefix = if ('@' in authority) "$userInfo@" else ""
            URI("https://" + prefix + ascii + hostAndPort.removePrefix(host)).parseServerAuthority()
        }
    }.getOrNull() ?: return null
    if (server.host.isNullOrEmpty() || server.port > 65535) return null
    return value
}

internal fun parseSubmissionUrl(value: Any?): String? {
    if (value == null || value is String && value.isBlank()) return null
    return requireNotNull(validSubmissionUrl(value as? String)) { "提出先URLが正しくありません" }
}
