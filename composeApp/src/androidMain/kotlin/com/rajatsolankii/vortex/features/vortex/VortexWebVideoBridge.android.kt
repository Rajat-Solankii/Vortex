package com.rajatsolankii.vortex.features.vortex

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Connects a [VortexWebVideoController] to the `<video>` inside an embed web player.
 *
 * A script is injected at document start into every frame (cross-origin player iframes
 * included). Each frame reports its largest video; the frame with the biggest playable video
 * becomes the target for play / pause / seek commands.
 */
internal class VortexWebVideoBridge(
    private val controller: VortexWebVideoController,
) {
    private data class FrameState(val area: Long, val ready: Int)

    private val frames = LinkedHashMap<JavaScriptReplyProxy, FrameState>()
    private var activeProxy: JavaScriptReplyProxy? = null
    private var tookOver = false

    /** Returns false when this WebView can't inject into frames; the site's own UI is then used. */
    fun install(webView: WebView): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            return false
        }
        val anyOrigin = setOf("*")
        WebViewCompat.addWebMessageListener(webView, BRIDGE_NAME, anyOrigin, ::onMessage)
        WebViewCompat.addDocumentStartJavaScript(webView, BRIDGE_JS, anyOrigin)
        return true
    }

    fun release() {
        controller.sender = null
        controller.reset()
        frames.clear()
        activeProxy = null
        tookOver = false
    }

    // Called on the UI thread for every state message from any frame.
    @Suppress("UNUSED_PARAMETER")
    private fun onMessage(
        view: WebView,
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy,
    ) {
        val json = message.data?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        if (json.optString("t") != "state") return
        val ready = json.optInt("ready")
        val duration = json.optLong("dur")
        if (ready < 1 && duration <= 0L) return
        frames[replyProxy] = FrameState(area = json.optLong("area"), ready = ready)

        val best = frames.maxByOrNull { (_, state) -> state.area * 10 + state.ready }?.key ?: return
        if (best != activeProxy) {
            activeProxy = best
            tookOver = false
            controller.sender = { command -> runCatching { best.postMessage(command) } }
        }
        if (replyProxy != activeProxy) return

        if (!tookOver && ready >= 1) {
            tookOver = true
            // Hide the site's player chrome, make the video fill its frame and start playback.
            replyProxy.postMessage("""{"cmd":"takeover"}""")
            replyProxy.postMessage("""{"cmd":"play"}""")
        }
        controller.onState(
            positionMs = json.optLong("cur"),
            durationMs = duration,
            bufferedMs = json.optLong("buf"),
            paused = json.optBoolean("paused", true),
            buffering = json.optBoolean("waiting"),
            speed = json.optDouble("rate", 1.0).toFloat(),
        )
    }

    companion object {
        private const val BRIDGE_NAME = "VortexVideoBridge"

        private val BRIDGE_JS = """
            (function () {
              if (window.__vortexVideoBridge) return;
              window.__vortexVideoBridge = true;
              var bridge = window.$BRIDGE_NAME;
              if (!bridge) return;
              var active = null;
              var takenOver = false;
              var startedAt = Date.now();
              var playClicks = 0;
              var playSelectors = [
                '.plyr__control--overlaid', '.vjs-big-play-button', '.jw-icon-display',
                '.jw-display-icon-container', '#bigPlay', '.play-button', '.big-play',
                '[aria-label*="play" i]', '[class*="play-btn" i]', '[class*="playButton" i]',
                'button[class*="play" i]'
              ];

              function area(v) {
                var r = v.getBoundingClientRect();
                return Math.max(0, r.width) * Math.max(0, r.height);
              }
              function pick() {
                var list = document.querySelectorAll('video');
                var best = null, bestScore = -1;
                for (var i = 0; i < list.length; i++) {
                  var v = list[i];
                  var playable = v.readyState > 0 || (isFinite(v.duration) && v.duration > 0) || v.currentSrc;
                  if (!playable) continue;
                  var score = area(v) + (v.duration > 60 ? 1e9 : 0);
                  if (score > bestScore) { best = v; bestScore = score; }
                }
                return best;
              }
              function bufferedEnd(v) {
                try {
                  for (var i = 0; i < v.buffered.length; i++) {
                    if (v.buffered.start(i) <= v.currentTime + 0.5 && v.buffered.end(i) >= v.currentTime) {
                      return v.buffered.end(i);
                    }
                  }
                } catch (e) {}
                return v.currentTime;
              }
              function takeover(v) {
                if (takenOver) return;
                takenOver = true;
                try {
                  var css = document.createElement('style');
                  css.textContent =
                    'video::-webkit-media-controls,video::-webkit-media-controls-enclosure,' +
                    'video::-webkit-media-controls-panel{display:none!important;opacity:0!important}' +
                    'html,body{background:#000!important;overflow:hidden!important}';
                  (document.head || document.documentElement).appendChild(css);
                  v.controls = false;
                  v.removeAttribute('controls');
                  v.setAttribute('playsinline', '');
                  var props = {
                    position: 'fixed', top: '0', left: '0', width: '100vw', height: '100vh',
                    'max-width': 'none', 'max-height': 'none', 'z-index': '2147483647',
                    background: '#000', 'object-fit': 'contain', transform: 'none', margin: '0'
                  };
                  for (var k in props) v.style.setProperty(k, props[k], 'important');
                  v.muted = false;
                  if (v.volume === 0) v.volume = 1;
                } catch (e) {}
              }
              function play(v) {
                try {
                  var p = v.play();
                  if (p && p.catch) p.catch(function () { try { v.muted = true; v.play(); } catch (e) {} });
                } catch (e) {}
              }
              function pressSitePlay() {
                // The site's player usually waits for a tap before it loads the stream.
                if (playClicks >= 6) return;
                for (var i = 0; i < playSelectors.length; i++) {
                  var el = document.querySelector(playSelectors[i]);
                  if (el) { try { el.click(); playClicks++; } catch (e) {} return; }
                }
              }
              function tick() {
                var v = pick();
                if (!v) {
                  var age = Date.now() - startedAt;
                  if (age > 600 && age % 1200 < 420) pressSitePlay();
                  return;
                }
                active = v;
                var dur = isFinite(v.duration) ? v.duration : 0;
                bridge.postMessage(JSON.stringify({
                  t: 'state',
                  cur: Math.round(v.currentTime * 1000),
                  dur: Math.round(dur * 1000),
                  buf: Math.round(bufferedEnd(v) * 1000),
                  paused: v.paused,
                  waiting: !v.paused && v.readyState < 3,
                  rate: v.playbackRate || 1,
                  ready: v.readyState,
                  area: Math.round(area(v))
                }));
              }
              bridge.addEventListener('message', function (event) {
                var c;
                try { c = JSON.parse(event.data); } catch (e) { return; }
                var v = active || pick();
                if (!v) return;
                if (c.cmd === 'takeover') takeover(v);
                else if (c.cmd === 'play') play(v);
                else if (c.cmd === 'pause') v.pause();
                else if (c.cmd === 'seek') { try { v.currentTime = c.ms / 1000; } catch (e) {} }
                else if (c.cmd === 'rate') { try { v.playbackRate = c.value; } catch (e) {} }
                tick();
              });
              setInterval(tick, 400);
            })();
        """.trimIndent()
    }
}
