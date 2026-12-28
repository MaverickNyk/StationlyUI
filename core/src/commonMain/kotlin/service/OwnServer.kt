package com.stationly.core.service

import io.ktor.http.Url

/**
 * Whether [url] points at our own backend, the one [base] names: same scheme,
 * host and port.
 *
 * Every request on the shared client carries the app key (and, on a `/user/`
 * path, the person's sign-in token), so a download from a link the server
 * sends must not go anywhere else. A link that does is simply not fetched.
 */
internal fun isOwnServer(url: String, base: String): Boolean {
    val target = runCatching { Url(url) }.getOrNull() ?: return false
    val ours = runCatching { Url(base) }.getOrNull() ?: return false
    if (target.host.isBlank()) return false
    return target.protocol == ours.protocol &&
        target.host.equals(ours.host, ignoreCase = true) &&
        target.port == ours.port
}
