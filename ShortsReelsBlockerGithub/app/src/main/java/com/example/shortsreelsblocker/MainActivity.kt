package com.example.shortsreelsblocker

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar

    private val youtubeHome = "https://www.youtube.com/"
    private val instagramHome = "https://www.instagram.com/"
    private val facebookHome = "https://www.facebook.com/"

    // JS jo har page load ke baad inject hota hai:
    // 1) SPA navigation (pushState/replaceState) ko pakadta hai — yeh WebView ke
    //    shouldOverrideUrlLoading se miss ho jaata hai kyunki SPA navigation mein
    //    naya network request nahi jaata.
    // 2) Shorts/Reels buttons, tabs, thumbnails ko CSS se hide karta hai.
    private val blockerJs = """
        (function() {
          if (window.__blockerInjected) return;
          window.__blockerInjected = true;

          function getRedirectTarget(url) {
            if (/youtube\.com\/shorts\//i.test(url)) return "https://www.youtube.com/";
            if (/instagram\.com\/reels?\//i.test(url)) return "https://www.instagram.com/";
            if (/facebook\.com\/reels?\//i.test(url)) return "https://www.facebook.com/";
            return null;
          }

          function checkCurrentUrl() {
            var target = getRedirectTarget(location.href);
            if (target) { window.location.replace(target); }
          }

          checkCurrentUrl();

          var origPush = history.pushState;
          var origReplace = history.replaceState;
          history.pushState = function() { origPush.apply(this, arguments); checkCurrentUrl(); };
          history.replaceState = function() { origReplace.apply(this, arguments); checkCurrentUrl(); };
          window.addEventListener('popstate', checkCurrentUrl);

          var host = location.hostname;
          var css = "";
          if (host.indexOf("youtube.com") !== -1) {
            css = 'ytd-rich-shelf-renderer[is-shorts], ytd-reel-shelf-renderer, ytd-guide-entry-renderer:has(a[title="Shorts"]), ytd-mini-guide-entry-renderer:has(a[title="Shorts"]), ytm-pivot-bar-item-renderer:has(.pivot-shorts), ytm-reel-shelf-renderer, ytm-shorts-lockup-view-model, ytd-video-renderer:has(a[href^="/shorts/"]), ytd-grid-video-renderer:has(a[href^="/shorts/"]), ytd-compact-video-renderer:has(a[href^="/shorts/"]), a[title="Shorts"], [overlay-style="SHORTS"] { display: none !important; }';
          } else if (host.indexOf("instagram.com") !== -1) {
            css = 'a[href="/reels/"], a[href^="/reels/"], a[aria-label="Reels"], svg[aria-label="Reels"] { display: none !important; }';
          } else if (host.indexOf("facebook.com") !== -1) {
            css = 'a[href="/reel/"], a[href^="/reel/"], a[href^="/reels/"], a[aria-label="Reels"], div[aria-label="Reels"] { display: none !important; }';
          }

          function injectCss() {
            if (css && !document.getElementById('blocker-style')) {
              var s = document.createElement('style');
              s.id = 'blocker-style';
              s.textContent = css;
              (document.head || document.documentElement).appendChild(s);
            }
          }

          injectCss();

          setInterval(function() {
            checkCurrentUrl();
            injectCss();
          }, 500);
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)

        val btnYoutube = findViewById<Button>(R.id.btnYoutube)
        val btnInstagram = findViewById<Button>(R.id.btnInstagram)
        val btnFacebook = findViewById<Button>(R.id.btnFacebook)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.userAgentString =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {

            // Layer 1: real navigation / link clicks — fastest, stops the
            // blocked page from ever loading.
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                val target = getBlockedRedirect(url)
                if (target != null) {
                    view.loadUrl(target)
                    return true
                }
                return false
            }

            // Layer 2: extra safety check the instant a navigation starts.
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                progressBar.visibility = View.VISIBLE
                if (url != null) {
                    val target = getBlockedRedirect(url)
                    if (target != null) {
                        view.stopLoading()
                        view.loadUrl(target)
                    }
                }
            }

            // Layer 3: inject the JS/CSS watcher for SPA navigation + hiding UI.
            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                progressBar.visibility = View.GONE
                view.evaluateJavascript(blockerJs, null)
            }
        }

        btnYoutube.setOnClickListener { webView.loadUrl(youtubeHome) }
        btnInstagram.setOnClickListener { webView.loadUrl(instagramHome) }
        btnFacebook.setOnClickListener { webView.loadUrl(facebookHome) }

        if (savedInstanceState == null) {
            webView.loadUrl(youtubeHome)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun getBlockedRedirect(url: String): String? {
        return when {
            Regex("youtube\\.com/shorts/", RegexOption.IGNORE_CASE).containsMatchIn(url) -> youtubeHome
            Regex("instagram\\.com/reels?/", RegexOption.IGNORE_CASE).containsMatchIn(url) -> instagramHome
            Regex("facebook\\.com/reels?/", RegexOption.IGNORE_CASE).containsMatchIn(url) -> facebookHome
            else -> null
        }
    }
}
