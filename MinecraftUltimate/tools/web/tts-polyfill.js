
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
