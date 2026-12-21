/* Musica TV: stile leggero + comandi multimediali. Iniettato dall'app in ogni pagina di Apple Music. */
(function () {
  if (window.__musicjs) return;
  window.__musicjs = 1;
  var st = document.createElement('style');
  st.textContent =
    '*{cursor:none!important;-webkit-tap-highlight-color:transparent}' +
    '::-webkit-scrollbar{display:none!important}' +
    // niente sfocature "vetro" e animazioni lunghe: sono la causa principale della lentezza su una TV
    '*,*::before,*::after{-webkit-backdrop-filter:none!important;backdrop-filter:none!important;' +
    'transition-duration:.01s!important;transition-delay:0s!important;scroll-behavior:auto!important}';
  (document.head || document.documentElement).appendChild(st);

  var SEL = 'a[href],button,[role=button],[role=link],[role=menuitem],[tabindex]';
  function collect(root, out) {
    var list = root.querySelectorAll('*');
    for (var i = 0; i < list.length; i++) {
      var e = list[i];
      if (e.matches(SEL)) out.push(e);
      if (e.shadowRoot) collect(e.shadowRoot, out);
    }
    return out;
  }
  function clickLabel(re) {
    var els = collect(document, []);
    for (var i = 0; i < els.length; i++) {
      var l = (els[i].getAttribute('aria-label') || els[i].getAttribute('title') || '');
      if (re.test(l) && els[i].getBoundingClientRect().width > 0) { els[i].click(); return true; }
    }
    return false;
  }
  window.__tvMedia = function (cmd) {
    try {
      var mk = window.MusicKit && MusicKit.getInstance && MusicKit.getInstance();
      if (mk) {
        if (cmd === 'toggle') { if (mk.isPlaying) mk.pause(); else mk.play(); return 'mk'; }
        if (cmd === 'play') { mk.play(); return 'mk'; }
        if (cmd === 'pause') { mk.pause(); return 'mk'; }
        if (cmd === 'next') { mk.skipToNextItem(); return 'mk'; }
        if (cmd === 'prev') { mk.skipToPreviousItem(); return 'mk'; }
      }
    } catch (x) {}
    var re = {
      toggle: /^(pausa|pause|riproduci|play)$/i, play: /^(riproduci|play)$/i, pause: /^(pausa|pause)$/i,
      next: /(successiv|next|avanti)/i, prev: /(precedent|previous|indietro)/i
    }[cmd];
    if (re && clickLabel(re)) return 'ui';
    var m = document.querySelector('audio,video');
    if (m && (cmd === 'toggle' || cmd === 'play' || cmd === 'pause')) {
      if (cmd === 'pause' || (cmd === 'toggle' && !m.paused)) m.pause(); else m.play();
      return 'el';
    }
    return 'none';
  };
  function report(ev) {
    var t = ev.target;
    if (!t || (t.tagName !== 'AUDIO' && t.tagName !== 'VIDEO')) return;
    var any = false, ms = document.querySelectorAll('audio,video');
    for (var i = 0; i < ms.length; i++) if (!ms[i].paused && !ms[i].ended) any = true;
    try { window.TVBridge && TVBridge.playing(any); } catch (x) {}
  }
  ['play', 'playing', 'pause', 'ended', 'emptied'].forEach(function (n) { document.addEventListener(n, report, true); });
})();
