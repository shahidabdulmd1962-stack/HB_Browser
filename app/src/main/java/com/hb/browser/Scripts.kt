package com.hb.browser

object Scripts {

    /**
     * Page load-er shuru-te chole.
     * 1) Page ke "visible" dekhay (background play)
     * 2) Video play/pause app ke jana-y (notification)
     * 3) YouTube ad block
     */
    const val MAIN = """
(function(){
 if(window.__hbHooked)return;
 window.__hbHooked=true;

 function def(o,k,v){try{Object.defineProperty(o,k,{get:function(){return v},configurable:true})}catch(e){}}
 def(document,'hidden',false);
 def(document,'webkitHidden',false);
 def(document,'visibilityState','visible');
 def(document,'webkitVisibilityState','visible');
 document.hasFocus=function(){return true};
 ['visibilitychange','webkitvisibilitychange','blur'].forEach(function(n){
   document.addEventListener(n,function(e){e.stopImmediatePropagation()},true);
   window.addEventListener(n,function(e){e.stopImmediatePropagation()},true);
 });

 function report(){try{
   var v=document.querySelector('video');
   HBAndroid.onState(!!v&&!v.paused&&!v.ended,document.title||'');
 }catch(e){}}
 ['play','pause','ended','playing'].forEach(function(n){document.addEventListener(n,report,true)});
 setInterval(report,2000);

 if(!/(^|\.)youtube\.com${'$'}/.test(location.hostname))return;

 var css='ytd-ad-slot-renderer,ytm-ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer,ytd-banner-promo-renderer,ytd-statement-banner-renderer,ytm-statement-banner-renderer,ytm-mealbar-promo-renderer,ytm-companion-slot,ytd-companion-slot-renderer,#player-ads,#masthead-ad,.masthead-ad,.ytp-ad-overlay-container,.ytp-ad-image-overlay,.ytp-ad-text-overlay,.video-ads{display:none!important}';
 function addCss(){
   try{var s=document.createElement('style');s.textContent=css;(document.head||document.documentElement).appendChild(s);}catch(e){}
 }
 if(document.documentElement){addCss();}else{document.addEventListener('DOMContentLoaded',addCss);}

 function clean(o,d){
   d=d||0;
   if(!o||typeof o!=='object'||d>3)return;
   if(o.adPlacements)delete o.adPlacements;
   if(o.playerAds)delete o.playerAds;
   if(o.adSlots)delete o.adSlots;
   if(o.playerResponse)clean(o.playerResponse,d+1);
   if(Array.isArray(o)){for(var i=0;i<o.length&&i<12;i++)clean(o[i],d+1);}
 }
 var _parse=JSON.parse;
 JSON.parse=function(){var r=_parse.apply(this,arguments);try{clean(r)}catch(e){}return r};
 try{
   var _json=Response.prototype.json;
   Response.prototype.json=function(){return _json.apply(this,arguments).then(function(r){try{clean(r)}catch(e){}return r})};
 }catch(e){}
 try{
   var _ipr;
   Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,
     get:function(){return _ipr},
     set:function(v){try{clean(v)}catch(e){}_ipr=v}});
 }catch(e){}

 var wasAd=false,pm=false,pr=1;
 function tick(){try{
   var p=document.querySelector('.html5-video-player');
   var v=document.querySelector('video.html5-main-video')||document.querySelector('video');
   var ad=!!(p&&(p.classList.contains('ad-showing')||p.classList.contains('ad-interrupting')));
   var sk=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-container button');
   if(sk)sk.click();
   var cl=document.querySelector('.ytp-ad-overlay-close-button');
   if(cl)cl.click();
   if(ad&&v){
     if(!wasAd){wasAd=true;pm=v.muted;pr=v.playbackRate;}
     v.muted=true;
     v.playbackRate=16;
     if(isFinite(v.duration)&&v.duration>0&&v.currentTime<v.duration-0.1){v.currentTime=v.duration;}
   }else if(wasAd&&v){
     wasAd=false;v.muted=pm;v.playbackRate=pr;
   }
 }catch(e){}}
 setInterval(tick,300);
})();
"""
}
