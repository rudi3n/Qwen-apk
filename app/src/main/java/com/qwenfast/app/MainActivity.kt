package com.qwenfast.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var client: OkHttpClient
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val staticRe = Regex(
        ".*\\.(js|css|woff2?|ttf|png|jpe?g|webp|svg|gif|ico)$",
        RegexOption.IGNORE_CASE
    )

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)

        client = OkHttpClient.Builder()
            .cache(Cache(File(cacheDir, "http"), 300L * 1024 * 1024))
            .addNetworkInterceptor { chain ->
                val res = chain.proceed(chain.request())
                if (staticRe.matches(chain.request().url.encodedPath))
                    res.newBuilder().removeHeader("Pragma")
                        .header("Cache-Control", "public, max-age=31536000").build()
                else res
            }.build()

        web = WebView(this)
        setContentView(web)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                v: WebView, r: WebResourceRequest
            ): WebResourceResponse? {
                val url = r.url
                val host = url.host ?: return null
                val ok = host.contains("qwen") || host.contains("alicdn") ||
                    host.contains("alibaba")
                if (r.method != "GET" || !ok ||
                    !staticRe.matches(url.encodedPath ?: "")) return null
                return try {
                    val rb = Request.Builder().url(url.toString())
                    r.requestHeaders.forEach { (k, v2) ->
                        if (!k.equals("Accept-Encoding", true)) rb.header(k, v2)
                    }
                    val res = client.newCall(rb.build()).execute()
                    val mime = res.header("Content-Type")
                        ?.substringBefore(";")?.trim() ?: "application/octet-stream"
                    val headers = HashMap<String, String>()
                    res.headers.forEach { (k, v2) ->
                        if (!k.equals("Content-Encoding", true) &&
                            !k.equals("Content-Length", true)) headers[k] = v2
                    }
                    WebResourceResponse(
                        mime, "utf-8", res.code,
                        res.message.ifEmpty { "OK" }, headers, res.body?.byteStream()
                    )
                } catch (e: Exception) { null }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                w: WebView, cb: ValueCallback<Array<Uri>>,
                p: FileChooserParams
            ): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return try {
                    startActivityForResult(p.createIntent(), 1); true
                } catch (e: Exception) { fileCb = null; false }
            }
        }

        if (b == null) web.loadUrl("https://chat.qwen.ai") else web.restoreState(b)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == 1) {
            fileCb?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(res, data)
            )
            fileCb = null
        } else super.onActivityResult(req, res, data)
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o); web.saveState(o)
    }

    override fun onPause() {
        super.onPause(); CookieManager.getInstance().flush()
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
