package com.hb.browser

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity(), UiListener {

    companion object { const val EXTRA_EXIT = "exit" }

    private lateinit var container: FrameLayout
    private lateinit var urlBar: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabBtn: TextView
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------------- Lifecycle ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_EXIT, false)) { exitApp(); return }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        buildUi()
        TabManager.ui = this
        TabManager.attach(this)

        val link = intent.data?.toString()
        if (TabManager.tabs.isEmpty()) {
            TabManager.newTab(this, link ?: TabManager.HOME)
        } else if (link != null) {
            TabManager.newTab(this, link)
        }
        for (t in TabManager.tabs) addTabView(t)
        showCurrent()

        startForegroundService(Intent(this, PlaybackService::class.java))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_EXIT, false)) { exitApp(); return }
        intent.data?.let { openNewTab(it.toString()) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val cur = TabManager.currentTab()
        when {
            customView != null -> onHideCustom()
            cur != null && cur.web.canGoBack() -> cur.web.goBack()
            else -> moveTaskToBack(true) // app background-e jabe, video cholbe
        }
    }

    private fun exitApp() {
        TabManager.shutdown()
        stopService(Intent(this, PlaybackService::class.java))
        finishAndRemoveTask()
    }

    override fun onDestroy() {
        if (::container.isInitialized) {
            for (t in TabManager.tabs) container.removeView(t.web)
            TabManager.detach(this)
        }
        super.onDestroy()
    }

    // ---------------- UI ----------------

    private fun iconButton(res: Int, onClick: (View) -> Unit): ImageButton {
        val b = ImageButton(this)
        b.setImageResource(res)
        b.setBackgroundColor(Color.TRANSPARENT)
        b.setColorFilter(Color.WHITE)
        b.setOnClickListener { onClick(it) }
        return b
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(Color.parseColor("#0F172A"))
        bar.setPadding(dp(4), dp(4), dp(4), dp(4))

        val home = iconButton(android.R.drawable.ic_menu_compass) { loadUrl(TabManager.HOME) }

        urlBar = EditText(this)
        urlBar.setSingleLine()
        urlBar.hint = "Search or type URL"
        urlBar.setHintTextColor(Color.GRAY)
        urlBar.setTextColor(Color.WHITE)
        urlBar.textSize = 14f
        urlBar.imeOptions = EditorInfo.IME_ACTION_GO
        urlBar.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        urlBar.setOnEditorActionListener { v, id, _ ->
            if (id == EditorInfo.IME_ACTION_GO) {
                loadUrl(v.text.toString())
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
                true
            } else false
        }

        tabBtn = TextView(this)
        tabBtn.gravity = Gravity.CENTER
        tabBtn.setTextColor(Color.WHITE)
        tabBtn.textSize = 13f
        val box = GradientDrawable()
        box.setStroke(dp(2), Color.WHITE)
        box.cornerRadius = dp(5).toFloat()
        tabBtn.background = box
        tabBtn.setOnClickListener { showTabs() }

        val menu = iconButton(android.R.drawable.ic_menu_more) { showMenu(it) }

        bar.addView(home, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(urlBar, LinearLayout.LayoutParams(0, -2, 1f))
        val tabLp = LinearLayout.LayoutParams(dp(28), dp(28))
        tabLp.marginStart = dp(6)
        tabLp.marginEnd = dp(2)
        bar.addView(tabBtn, tabLp)
        bar.addView(menu, LinearLayout.LayoutParams(dp(40), dp(40)))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.visibility = View.GONE

        container = FrameLayout(this)

        root.addView(bar, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun loadUrl(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(" ") && t.contains(".") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        TabManager.currentTab()?.web?.loadUrl(url)
    }

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "New tab")
        m.menu.add(0, 2, 1, "Reload")
        m.menu.add(0, 3, 2, "Forward")
        m.menu.add(0, 4, 3, "Close this tab")
        m.menu.add(0, 5, 4, "Exit app")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> openNewTab(TabManager.HOME)
                2 -> TabManager.currentTab()?.web?.reload()
                3 -> {
                    val w = TabManager.currentTab()?.web
                    if (w != null && w.canGoForward()) w.goForward()
                }
                4 -> closeTab(TabManager.current)
                5 -> exitApp()
            }
            true
        }
        m.show()
    }

    // ---------------- Tabs ----------------

    private fun addTabView(tab: Tab) {
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        container.addView(tab.web, FrameLayout.LayoutParams(-1, -1))
    }

    private fun openNewTab(url: String) {
        val t = TabManager.newTab(this, url)
        addTabView(t)
        showCurrent()
    }

    private fun switchTab(i: Int) {
        TabManager.current = i
        showCurrent()
    }

    private fun closeTab(i: Int) {
        val t = TabManager.tabs.getOrNull(i) ?: return
        container.removeView(t.web)
        TabManager.close(i)
        if (TabManager.tabs.isEmpty()) openNewTab(TabManager.HOME) else showCurrent()
    }

    private fun showCurrent() {
        for ((i, t) in TabManager.tabs.withIndex()) {
            t.web.visibility = if (i == TabManager.current) View.VISIBLE else View.INVISIBLE
        }
        urlBar.setText(TabManager.currentTab()?.url ?: "")
        tabBtn.text = TabManager.tabs.size.toString()
        progress.visibility = View.GONE
    }

    private fun showTabs() {
        val a = this@MainActivity
        val dlg = Dialog(a, android.R.style.Theme_DeviceDefault_Light_NoActionBar)

        val root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)

        val header = LinearLayout(a)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setBackgroundColor(Color.parseColor("#0F172A"))
        header.setPadding(dp(16), dp(8), dp(8), dp(8))

        val title = TextView(a)
        title.setTextColor(Color.WHITE)
        title.textSize = 18f

        val add = Button(a)
        add.text = "+ New tab"
        add.setOnClickListener {
            openNewTab(TabManager.HOME)
            dlg.dismiss()
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(add, LinearLayout.LayoutParams(-2, -2))

        val list = LinearLayout(a)
        list.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(a)
        scroll.addView(list)

        fun rebuild() {
            title.text = "Tabs (" + TabManager.tabs.size + ")"
            list.removeAllViews()
            for ((i, t) in TabManager.tabs.withIndex()) {
                val row = LinearLayout(a)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(10), dp(4), dp(10))
                if (i == TabManager.current) row.setBackgroundColor(Color.parseColor("#E8F0FE"))

                val texts = LinearLayout(a)
                texts.orientation = LinearLayout.VERTICAL

                val tTitle = TextView(a)
                tTitle.text = (if (t.playing) "\u25B6 " else "") + t.title.ifBlank { "New tab" }
                tTitle.textSize = 15f
                tTitle.setTextColor(Color.BLACK)
                tTitle.maxLines = 1
                tTitle.ellipsize = TextUtils.TruncateAt.END

                val tUrl = TextView(a)
                tUrl.text = t.url
                tUrl.textSize = 12f
                tUrl.setTextColor(Color.GRAY)
                tUrl.maxLines = 1
                tUrl.ellipsize = TextUtils.TruncateAt.END

                texts.addView(tTitle)
                texts.addView(tUrl)

                val close = ImageButton(a)
                close.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                close.setBackgroundColor(Color.TRANSPARENT)
                close.setOnClickListener {
                    closeTab(i)
                    rebuild()
                }

                row.setOnClickListener {
                    switchTab(i)
                    dlg.dismiss()
                }
                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)))
                list.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
        }
        rebuild()

        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dlg.setContentView(root)
        dlg.show()
        dlg.window?.setLayout(-1, -1)
    }

    // ---------------- UiListener ----------------

    override fun onTabUpdated(tab: Tab) {
        tabBtn.text = TabManager.tabs.size.toString()
        if (tab === TabManager.currentTab() && !urlBar.hasFocus()) urlBar.setText(tab.url)
    }

    override fun onProgress(tab: Tab, p: Int) {
        if (tab !== TabManager.currentTab()) return
        progress.progress = p
        progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE
    }

    @Suppress("DEPRECATION")
    override fun onShowCustom(v: View, cb: WebChromeClient.CustomViewCallback) {
        customView = v
        customCb = cb
        (window.decorView as FrameLayout).addView(v, FrameLayout.LayoutParams(-1, -1))
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    @Suppress("DEPRECATION")
    override fun onHideCustom() {
        customView?.let { (window.decorView as FrameLayout).removeView(it) }
        customView = null
        customCb?.onCustomViewHidden()
        customCb = null
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}
