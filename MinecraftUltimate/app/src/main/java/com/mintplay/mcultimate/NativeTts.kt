package com.mintplay.mcultimate

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.util.Locale

/**
 * Android WebView has no speechSynthesis. This bridge backs a small JS polyfill
 * (see [POLYFILL]) with the system TextToSpeech engine, so the narrator speaks
 * with the same timing callbacks (start / boundary / end) the web player expects.
 */
class NativeTts(context: Context, private val web: () -> WebView?) {
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            val r = tts.setLanguage(Locale.JAPANESE)
            ready = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            post("window.__ttsReady&&window.__ttsReady(${if (ready) "true" else "false"})")
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = post("window.__ttsEv&&__ttsEv('$id','start',0)")
            override fun onDone(id: String) = post("window.__ttsEv&&__ttsEv('$id','end',0)")
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = post("window.__ttsEv&&__ttsEv('$id','end',0)")
            override fun onError(id: String, errorCode: Int) = post("window.__ttsEv&&__ttsEv('$id','end',0)")
            override fun onStop(id: String, interrupted: Boolean) = post("window.__ttsEv&&__ttsEv('$id','end',0)")
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) =
                post("window.__ttsEv&&__ttsEv('$id','b',$start)")
        })
    }

    private fun post(js: String) {
        val w = web() ?: return
        w.post { w.evaluateJavascript(js, null) }
    }

    @JavascriptInterface fun isReady(): Boolean = ready

    @JavascriptInterface
    fun speak(id: String, text: String, rate: Float, pitch: Float, volume: Float) {
        if (!ready) { post("window.__ttsEv&&__ttsEv('$id','end',0)"); return }
        tts.setSpeechRate(rate.coerceIn(0.5f, 2.5f))
        tts.setPitch(pitch.coerceIn(0.5f, 2f))
        val p = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f)) }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, p, id)
    }

    @JavascriptInterface fun cancel() { tts.stop() }
    @JavascriptInterface fun speaking(): Boolean = tts.isSpeaking

    fun shutdown() { tts.stop(); tts.shutdown() }

    companion object {
        const val POLYFILL = """
(function(){
  if(!window.AndroidTTS)return;
  var seq=0,live={};
  function U(t){this.text=t||'';this.lang='ja-JP';this.rate=1;this.pitch=1;this.volume=1;this.voice=null;
    this.onstart=null;this.onend=null;this.onerror=null;this.onboundary=null;}
  window.SpeechSynthesisUtterance=U;
  var V=[{name:'Android 日本語',lang:'ja-JP',localService:true,default:true,voiceURI:'android-ja'}];
  var S={pending:false,paused:false,onvoiceschanged:null,
    get speaking(){try{return AndroidTTS.speaking();}catch(e){return false;}},
    getVoices:function(){return V;},
    speak:function(u){var id='u'+(++seq);live[id]=u;AndroidTTS.speak(id,u.text,+u.rate||1,+u.pitch||1,u.volume==null?1:+u.volume);},
    cancel:function(){var k=Object.keys(live);live={};AndroidTTS.cancel();
      k.forEach(function(id){});},
    pause:function(){},resume:function(){},
    addEventListener:function(n,f){if(n==='voiceschanged')S.onvoiceschanged=f;},removeEventListener:function(){}};
  try{Object.defineProperty(window,'speechSynthesis',{value:S,configurable:true});}catch(e){window.speechSynthesis=S;}
  window.__ttsEv=function(id,ev,idx){var u=live[id];if(!u)return;
    if(ev==='start'&&u.onstart)u.onstart({utterance:u});
    else if(ev==='b'&&u.onboundary)u.onboundary({utterance:u,charIndex:idx,name:'word'});
    else if(ev==='end'){delete live[id];if(u.onend)u.onend({utterance:u});}};
  window.__ttsReady=function(){if(S.onvoiceschanged)try{S.onvoiceschanged();}catch(e){}};
})();
"""
    }
}
