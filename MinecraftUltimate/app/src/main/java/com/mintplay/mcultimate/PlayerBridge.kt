package com.mintplay.mcultimate

import android.webkit.WebView
import org.json.JSONObject

/** Playback state read back from the web player once per poll. */
data class PlayerState(
    val ready: Boolean = false,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val t: Float = 0f,
    val end: Float = 1f,
    val subs: Boolean = true,
    val sound: Boolean = true,
    val voice: Boolean = true,
    val speed: String = "1×",
    val chapter: String = "",
    val exploring: Boolean = false,
    /** Label of the page's "continue from m:ss" button, empty when there is nothing to resume. */
    val resume: String = "",
    /** The page is still building its world: the load buttons are not usable yet. */
    val busy: Boolean = false,
)

/** Thin, typed wrapper over the JavaScript the bundled player already exposes. */
class PlayerBridge(private val web: WebView) {
    private fun js(code: String, cb: ((String) -> Unit)? = null) =
        web.evaluateJavascript("(function(){try{$code}catch(e){return null}})()") { cb?.invoke(it) }

    private fun click(id: String) = js("var b=document.getElementById('$id');if(b&&!b.disabled)b.click();")

    fun load() = click("load")
    fun resume() = click("resume")
    fun togglePlay() = click("play")
    fun toggleSubs() = click("cap")
    fun toggleSound() = click("snd")
    fun toggleVoice() = click("voc")
    fun cycleSpeed() = click("spd")
    fun toggleExplore() = click("exp")
    fun seekBy(sec: Float) = js("window.__muSeek&&window.__muSeek($sec);")
    fun seekTo(sec: Float) = js("window.__mc&&window.__mc.seek($sec);")
    fun playAt(sec: Float) = js("if(window.__mc){window.__mc.seek($sec);window.__mc.play();}")

    fun chapters(cb: (List<Pair<Float, String>>) -> Unit) = js(
        "var c=document.getElementById('chap');if(!c)return '[]';var a=[];" +
            "for(var i=0;i<c.options.length;i++){var o=c.options[i];if(o.value!=='')a.push([+o.value,o.textContent]);}return JSON.stringify(a);"
    ) { raw ->
        try {
            val arr = org.json.JSONArray(JSONObject("{\"v\":$raw}").getString("v"))
            cb((0 until arr.length()).map { arr.getJSONArray(it).let { e -> e.getDouble(0).toFloat() to e.getString(1) } })
        } catch (_: Exception) { cb(emptyList()) }
    }

    fun chapter(d: Int) = js("window.__muChap&&window.__muChap($d);")

    /** Hides the web page's own chrome: the native controls replace it. The page also applies this itself at start-up when opened with ?native=1. */
    fun enterNativeMode(tv: Boolean) = js(
        "var h=document.documentElement;h.classList.add('native');" +
            (if (tv) "window.__muTV&&window.__muTV(true);" else "") +
            "if(!document.getElementById('native-css')){var s=document.createElement('style');s.id='native-css';" +
            "s.textContent='html.native .bar,html.native .mu-top,html.native #player>.top{display:none!important}html.native,html.native body{height:100%!important;padding:0!important;margin:0!important;overflow:hidden!important}html.native #player{padding:0!important;max-width:none!important;gap:0!important}html.native #stage{position:fixed!important;left:0!important;top:0!important;right:0!important;bottom:0!important;width:auto!important;height:auto!important;min-height:0!important;border:0!important;margin:0!important}html.native #gate .gbox{display:none!important}html.native #gate{background:rgba(7,10,13,.55)!important}';document.head.appendChild(s);}window.dispatchEvent(new Event('resize'));"
    )

    fun poll(onState: (PlayerState) -> Unit) = js(
        """
        var m=window.__mc;if(!m)return null;
        var g=document.getElementById('gate'),ld=document.getElementById('load');
        var on=function(id){var b=document.getElementById(id);return !b||b.getAttribute('aria-pressed')!=='false';};
        var sp=document.getElementById('spd'),ch=document.getElementById('chap'),ex=document.getElementById('exp');
        var chs='';if(ch&&ch.options){for(var i=ch.options.length-1;i>0;i--){if(+ch.options[i].value<=m.t+.5){chs=ch.options[i].textContent;break;}}}
        var pb=document.getElementById('play');
        var rs=document.getElementById('resume'),gen=!!(ld&&/生成中/.test(ld.textContent))||!!(rs&&rs.disabled);
        return JSON.stringify({ready:!!(g&&g.hidden),loading:gen&&!(g&&g.hidden),busy:!!(ld&&ld.disabled&&!gen),
          playing:!!(pb&&/停止|Pause/.test(pb.textContent)),t:m.t,end:m.TL.end,
          subs:on('cap'),sound:on('snd'),voice:on('voc'),speed:sp?sp.textContent:'1×',chapter:chs,
          exploring:!!(ex&&ex.getAttribute('aria-pressed')==='true'),
          resume:rs&&!rs.disabled?rs.textContent:''});
        """.trimIndent()
    ) { raw ->
        if (raw == null || raw == "null") return@js
        try {
            // evaluateJavascript returns the string JSON-encoded once more
            val o = JSONObject(JSONObject("{\"v\":$raw}").getString("v"))
            onState(
                PlayerState(
                    ready = o.optBoolean("ready"), loading = o.optBoolean("loading"),
                    playing = o.optBoolean("playing"), t = o.optDouble("t").toFloat(),
                    end = o.optDouble("end", 1.0).toFloat().coerceAtLeast(1f),
                    subs = o.optBoolean("subs", true), sound = o.optBoolean("sound", true),
                    voice = o.optBoolean("voice", true), speed = o.optString("speed", "1×"),
                    chapter = o.optString("chapter"), exploring = o.optBoolean("exploring"),
                    resume = o.optString("resume"), busy = o.optBoolean("busy"),
                )
            )
        } catch (_: Exception) { }
    }
}
