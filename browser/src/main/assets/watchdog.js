(function () {
  if (window.__wd) return;
  window.__wd = 1;
  var st = new WeakMap();           // video -> {t, since, soft}
  function check() {
    var vs = document.getElementsByTagName('video');
    for (var i = 0; i < vs.length; i++) {
      var v = vs[i], s = st.get(v);
      if (!s) { s = { t: -1, since: Date.now(), soft: 0 }; st.set(v, s); }
      var wants = !v.paused && !v.ended && v.readyState >= 0 && (v.currentSrc || v.src);
      var broken = wants && (v.error || v.networkState === 3);
      if (!wants || (v.currentTime !== s.t && !broken)) { s.t = v.currentTime; s.since = Date.now(); if (!wants) s.soft = 0; continue; }
      var waited = Date.now() - s.since;
      if (waited > 12000 && s.soft === 0) {          // primo tentativo: riparto dal punto in cui era
        s.soft = Date.now(); s.since = Date.now();
        try { var t = v.currentTime; v.load(); v.currentTime = t; var p = v.play(); if (p && p.catch) p.catch(function () {}); } catch (e) {}
      } else if (waited > 10000 && s.soft) {          // ancora fermo: ricarico la pagina
        try { TVBridge.stuck(); } catch (e) {}
        s.soft = 0; s.since = Date.now();
      }
    }
  }
  setInterval(check, 2000);
})();
