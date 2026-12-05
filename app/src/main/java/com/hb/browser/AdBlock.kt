package com.hb.browser

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** Known ad / tracking server-er request network level-e block kore. */
object AdBlock {

    private val blockedHosts = arrayOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "googletagservices.com", "adservice.google.com", "google-analytics.com",
        "2mdn.net", "ads.youtube.com", "adnxs.com", "taboola.com", "outbrain.com",
        "criteo.com", "criteo.net", "adsafeprotected.com", "moatads.com",
        "scorecardresearch.com", "amazon-adsystem.com", "pubmatic.com",
        "rubiconproject.com", "openx.net", "adform.net", "smartadserver.com",
        "casalemedia.com", "advertising.com", "adsrvr.org", "yieldmo.com",
        "popcash.net", "propellerads.com", "exoclick.com", "adcolony.com",
        "mopub.com", "applovin.com"
    )

    private val adPaths = arrayOf(
        "/pagead/", "/api/stats/ads", "/ptracking", "/get_midroll_",
        "/youtubei/v1/player/ad_break"
    )

    fun shouldBlock(url: String, host: String?): Boolean {
        val h = host ?: return false
        for (d in blockedHosts) {
            if (h == d || h.endsWith(".$d")) return true
        }
        if (h.endsWith("youtube.com") || h.endsWith("google.com")) {
            for (p in adPaths) {
                if (url.contains(p)) return true
            }
        }
        return false
    }

    fun empty(): WebResourceResponse =
        WebResourceResponse(
            "text/plain", "utf-8", 204, "No Content",
            emptyMap(), ByteArrayInputStream(ByteArray(0))
        )
}
