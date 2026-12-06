package io.github.akrishna87.podcasts.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.akrishna87.podcasts.PodcastViewModel
import io.github.akrishna87.podcasts.data.Episode
import io.github.akrishna87.podcasts.feed.YouTube

/**
 * A YouTube video podcast, in YouTube's own embedded player. YouTube doesn't let other apps play
 * its videos with their own player, so this one shows YouTube's. It stops when you leave it.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeScreen(vm: PodcastViewModel, e: Episode) {
    val context = LocalContext.current
    val id = YouTube.videoIdOf(e.audioUrl)
    val show = vm.podcastTitle(e.podcastId)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var fullView by remember { mutableStateOf<View?>(null) }
    var fullCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    fun close() {
        vm.closeYouTube()
    }
    BackHandler(enabled = true) {
        if (fullView != null) fullCallback?.onCustomViewHidden() else close()
    }
    DisposableEffect(e.id) {
        onDispose {
            // Stops the video and its sound when the screen goes.
            webView?.apply {
                loadUrl("about:blank")
                onPause()
                destroy()
            }
            webView = null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        TopBar(show, onBack = ::close)
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            if (id != null) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val root = this
                            val web = WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                setBackgroundColor(android.graphics.Color.BLACK)
                                webViewClient = object : WebViewClient() {
                                    // Links inside the player (the YouTube logo, "Watch on YouTube") open outside.
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                        val url = request.url.toString()
                                        if (url.startsWith("https://www.youtube.com/embed/") || url.startsWith("about:")) return false
                                        if (request.isForMainFrame) {
                                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                                            return true
                                        }
                                        return false
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                                        fullView = view
                                        fullCallback = callback
                                        (view.parent as? ViewGroup)?.removeView(view)
                                        root.addView(
                                            view,
                                            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                                        )
                                    }

                                    override fun onHideCustomView() {
                                        (fullView?.parent as? ViewGroup)?.removeView(fullView)
                                        fullView = null
                                        fullCallback = null
                                    }
                                }
                                val html = """
                                    <html><body style="margin:0;background:#000">
                                    <iframe style="position:absolute;inset:0;width:100%;height:100%;border:0"
                                      src="https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0&modestbranding=1"
                                      referrerpolicy="strict-origin-when-cross-origin"
                                      allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe>
                                    </body></html>
                                """.trimIndent()
                                loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
                            }
                            webView = web
                            addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("This video can't be shown here.", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(e.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(show, color = Palette.SubText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = {
                val watch = Uri.parse(e.audioUrl)
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, watch)) }
            }) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open in YouTube")
            }
            Text(
                "If the video won't play here, open it in the YouTube app.",
                color = Palette.Faint,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            val notes = e.description.trim().take(4000)
            if (notes.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(notes, fontSize = 14.sp, color = Palette.SubText)
            }
        }
    }
}
