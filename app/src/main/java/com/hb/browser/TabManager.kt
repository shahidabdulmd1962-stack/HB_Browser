package com.hb.browser

import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

interface UiListener {
    fun onTabUpdated(tab: Tab)
    fun onProgress(tab: Tab, p: Int)
    fun onShowCustom(v: View, cb: WebChromeClient.CustomViewCallback)
    fun onHideCustom()
}

/** Screen off / background hole-o WebView ke "visible" dhore rakhe, jate video na thame. */
class HBWebView(ctx: Context) : WebView(ctx) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility != View.GONE) super.onWindowVisibilityChanged(View.VISIBLE)
    }
}

class Tab(val web: HBWebView) {
    var title: String = "New tab"
    var url: String = ""
    var mediaTitle: String = ""
    var playing: Boolean = false
    var docStart: Boolean = false
}

/**
 * Sob tab ekhane thake (Activity-r bairey), tai app background-e gele
 * ba Activity destroy hole-o video chole.
 */
object TabManager {
    const val HOME = "https://m.youtube.com"

    val tabs = ArrayList<Tab>()
    var current = 0
    var mediaTab: Tab? = null
    var ui: UiListener? = null

    private val main = Handler(Looper.getMainLooper())

    val mediaPlaying: Boolean
        get() = mediaTab?.playing == true

    val mediaTitle: String
        get() {
            val t = mediaTab?.mediaTitle
            return if (t.isNullOrBlank()) "HB_Browser" else t
        }

    fun currentTab(): Tab? = tabs.getOrNull(current)

    // ---------------- Tab toiri / bondho ----------------

    fun newTab(activity: Activity, url: String): Tab {
        val tab = Tab(HBWebView(MutableContextWrapper(activity)))
        setup(tab)
        tabs.add(tab)
        current = tabs.lastIndex
        tab.web.loadUrl(url)
        return tab
    }

    fun close(index: Int) {
        val t = tabs.getOrNull(index) ?: return
        tabs.removeAt(index)
        if (mediaTab === t) mediaTab = null
        destroyTab(t)
        if (index < current) {
            current--
        } else if (current >= tabs.size) {
            current = (tabs.size - 1).coerceAtLeast(0)
        }
        PlaybackService.instance?.refresh()
    }

    fun shutdown() {
        for (t in tabs) destroyTab(t)
        tabs.clear()
        current = 0
        mediaTab = null
    }

    private fun destroyTab(t: Tab) {
        t.web.loadUrl("about:blank")
        (t.web.parent as? ViewGroup)?.removeView(t.web)
        t.web.destroy()
    }

    fun attach(activity: Activity) {
        for (t in tabs) (t.web.context as MutableContextWrapper).baseContext = activity
    }

    fun detach(app: Context) {
        for (t in tabs) {
            (t.web.parent as? ViewGroup)?.removeView(t.web)
            (t.web.context as MutableContextWrapper).baseContext = app.applicationContext
        }
        ui = null
    }

    // ---------------- WebView setup ----------------

    private fun setup(tab: Tab) {
        val wv = tab.web
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = userAgentString.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        wv.addJavascriptInterface(Bridge(tab), "HBAndroid")

        // Page-er script cholar AAGE-i hook boshiye dey (ad block-er jonno dorkari)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, Scripts.MAIN, setOf("*"))
            tab.docStart = true
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                val u = r.url
                return if (AdBlock.shouldBlock(u.toString(), u.host)) AdBlock.empty() else null
            }

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url.toString()
                return !(u.startsWith("http://") || u.startsWith("https://"))
            }

            override fun onPageStarted(v: WebView, url: String, f: Bitmap?) {
                tab.url = url
                if (!tab.docStart) v.evaluateJavascript(Scripts.MAIN, null)
                ui?.onTabUpdated(tab)
            }

            override fun onPageFinished(v: WebView, url: String) {
                tab.url = url
                tab.title = v.title ?: tab.title
                v.evaluateJavascript(Scripts.MAIN, null)
                ui?.onTabUpdated(tab)
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                ui?.onProgress(tab, p)
            }

            override fun onReceivedTitle(v: WebView, t: String) {
                tab.title = t
                ui?.onTabUpdated(tab)
            }

            override fun onShowCustomView(view: View, cb: CustomViewCallback) {
                ui?.onShowCustom(view, cb)
            }

            override fun onHideCustomView() {
                ui?.onHideCustom()
            }

            override fun getDefaultVideoPoster(): Bitmap =
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
    }

    // ---------------- Media state ----------------

    fun onMediaState(tab: Tab, p: Boolean, t: String) {
        if (!tabs.contains(tab)) return
        val clean = t.removeSuffix(" - YouTube").trim()
        var changed = false
        if (tab.playing != p) {
            tab.playing = p
            changed = true
        }
        if (clean.isNotEmpty() && tab.mediaTitle != clean) {
            tab.mediaTitle = clean
            changed = true
        }
        if (p && mediaTab !== tab) {
            // Notun tab-e video chalu hole onno tab-er video pause
            for (o in tabs) {
                if (o !== tab && o.playing) {
                    js(o, "document.querySelectorAll('video').forEach(function(v){v.pause()});")
                }
            }
            mediaTab = tab
            changed = true
        }
        if (changed) PlaybackService.instance?.refresh()
    }

    // ---------------- Controls (notification / headset) ----------------

    private fun js(tab: Tab, code: String) {
        main.post { tab.web.evaluateJavascript("(function(){$code})();", null) }
    }

    private fun target(): Tab? = mediaTab ?: currentTab()

    fun requestPlay(play: Boolean) {
        val t = target() ?: return
        js(t, "var v=document.querySelector('video'); if(v){ " + (if (play) "v.play()" else "v.pause()") + " }")
        t.playing = play
        if (play) mediaTab = t
        PlaybackService.instance?.refresh()
    }

    fun next() {
        val t = target() ?: return
        js(
            t,
            """var b=document.querySelector('.ytp-next-button,button[aria-label="Next video"],button[aria-label="Next"]');
               if(b){b.click();return;}
               var v=document.querySelector('video'); if(v&&isFinite(v.duration)){v.currentTime=v.duration;}"""
        )
    }

    fun prev() {
        val t = target() ?: return
        js(
            t,
            """var b=document.querySelector('.ytp-prev-button,button[aria-label="Previous video"],button[aria-label="Previous"]');
               if(b&&getComputedStyle(b).display!=='none'){b.click();return;}
               var v=document.querySelector('video'); if(v&&v.currentTime>5){v.currentTime=0;}else{history.back();}"""
        )
    }

    private class Bridge(private val tab: Tab) {
        @JavascriptInterface
        fun onState(playing: Boolean, title: String) {
            main.post { TabManager.onMediaState(tab, playing, title) }
        }
    }
}
