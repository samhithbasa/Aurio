package com.samhith.aurio.ui.video

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * YouTube's own embedded player. It picks the picture quality itself from the connection speed
 * and the size on screen, and changes it while playing.
 *
 * Taps go to the player. Vertical swipes are taken out and reported, so the feed can turn the page.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class VideoPlayerView(context: Context) : FrameLayout(context) {

    enum class State { WAITING, PLAYING, PAUSED, ENDED }

    var onState: (State) -> Unit = {}
    /** This video may not be shown here (removed, or its owner only allows youtube.com). */
    var onUnavailable: (videoId: String) -> Unit = {}
    var onSwipe: (dy: Float) -> Unit = {}
    var onSwipeEnd: (velocityY: Float) -> Unit = {}

    private var isReady = false
    private var currentId: String? = null
    private val web = WebView(context)

    init {
        web.setBackgroundColor(android.graphics.Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                if (request.url.scheme == "https") {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                return true
            }
        }
        web.addJavascriptInterface(Bridge(), "Aurio")
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // YouTube asks every app to say who it is, as https://<application id>
        val home = "https://${context.packageName.lowercase()}"
        web.loadDataWithBaseURL("$home/", page(home), "text/html", "utf-8", null)
    }

    /** Plays a video from its beginning. */
    fun play(videoId: String) {
        currentId = videoId
        if (isReady) run("player.loadVideoById({videoId:'${clean(videoId)}',startSeconds:0})")
    }

    fun pause() = run("player.pauseVideo()")
    fun resume() = run("player.playVideo()")

    fun stop() {
        currentId = null
        run("player.stopVideo()")
    }

    fun release() {
        onState = {}
        onUnavailable = {}
        removeView(web)
        web.destroy()
    }

    private fun run(script: String) {
        if (isReady) web.evaluateJavascript(script, null)
    }

    private fun clean(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private inner class Bridge {
        @JavascriptInterface
        fun ready() {
            post {
                isReady = true
                currentId?.let(::play)
            }
        }

        @JavascriptInterface
        fun state(code: Int) {
            post {
                when (code) {
                    0 -> onState(State.ENDED)
                    1 -> onState(State.PLAYING)
                    2 -> onState(State.PAUSED)
                    else -> onState(State.WAITING)
                }
            }
        }

        @JavascriptInterface
        fun error(id: String) {
            post { onUnavailable(id) }
        }
    }

    // --- Swipes ---
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var tracker: VelocityTracker? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
                track(event)
            }
            MotionEvent.ACTION_MOVE -> {
                track(event)
                val dy = event.rawY - downY
                if (abs(dy) > slop && abs(dy) > abs(event.rawX - downX)) {
                    lastY = event.rawY
                    return true
                }
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        track(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                onSwipe(event.rawY - lastY)
                lastY = event.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracker?.computeCurrentVelocity(1000)
                onSwipeEnd(if (event.actionMasked == MotionEvent.ACTION_UP) tracker?.yVelocity ?: 0f else 0f)
                tracker?.recycle()
                tracker = null
            }
        }
        return true
    }

    /** The view moves with the finger, so speed is measured on the screen and not inside the view. */
    private fun track(event: MotionEvent) {
        val copy = MotionEvent.obtain(event)
        copy.setLocation(event.rawX, event.rawY)
        tracker?.addMovement(copy)
        copy.recycle()
    }

    private fun page(home: String) = """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,#p{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style>
        </head><body><div id="p"></div>
        <script src="https://www.youtube.com/iframe_api"></script>
        <script>
        var player;
        function idNow(){try{return player.getVideoData().video_id||''}catch(e){return ''}}
        function onYouTubeIframeAPIReady(){
          player=new YT.Player('p',{width:'100%',height:'100%',
            playerVars:{autoplay:1,playsinline:1,controls:1,fs:0,rel:0,origin:'$home'},
            events:{
              onReady:function(){Aurio.ready()},
              onStateChange:function(e){Aurio.state(e.data)},
              onError:function(){Aurio.error(idNow())}
            }});
        }
        </script></body></html>
    """.trimIndent()

    companion object {
        fun openInYouTube(context: Context, videoId: String) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
