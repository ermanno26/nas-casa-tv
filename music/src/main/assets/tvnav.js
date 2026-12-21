/* Navigazione col telecomando per music.apple.com (frecce = sposta il focus, OK = clic).
   Iniettato dall'app a ogni pagina. Nessuna dipendenza. */
(function () {
  if (window.__tvnav) return;
  window.__tvnav = true;

  // ---- stile: anello di focus ben visibile, niente cursore, niente barre di scorrimento
  var st = document.createElement('style');
  st.textContent =
    '*{cursor:none!important;-webkit-tap-highlight-color:transparent}' +
    '::-webkit-scrollbar{display:none!important}' +
    ':focus{outline:4px solid #fa243c!important;outline-offset:3px!important;border-radius:10px}' +
    'input:focus,textarea:focus{outline-offset:1px!important}';
  (document.head || document.documentElement).appendChild(st);

  var SEL = 'a[href],button,input,select,textarea,summary,[role=button],[role=link],[role=tab],' +
            '[role=menuitem],[role=option],[role=switch],[role=checkbox],[role=slider],[tabindex]';

  function deepActive() {
    var a = document.activeElement;
    while (a && a.shadowRoot && a.shadowRoot.activeElement) a = a.shadowRoot.activeElement;
    return a;
  }

  function collect(root, out) {
    var list = root.querySelectorAll('*');
    for (var i = 0; i < list.length; i++) {
      var e = list[i];
      if (e.matches(SEL)) out.push(e);
      if (e.shadowRoot) collect(e.shadowRoot, out);
    }
    return out;
  }

  function usable(e) {
    if (e.disabled || e.getAttribute('aria-disabled') === 'true') return false;
    if (e.tabIndex < 0 && !/^(A|BUTTON|INPUT|SELECT|TEXTAREA|SUMMARY)$/.test(e.tagName) &&
        !e.getAttribute('role')) return false;
    if (e.getAttribute('tabindex') === '-1' && !e.getAttribute('role') &&
        !/^(A|BUTTON|INPUT)$/.test(e.tagName)) return false;
    if (e.type === 'hidden') return false;
    var r = e.getBoundingClientRect();
    if (r.width < 10 || r.height < 10) return false;
    var cs = getComputedStyle(e);
    if (cs.visibility === 'hidden' || cs.display === 'none' || +cs.opacity === 0) return false;
    // se e' dentro un contenitore nascosto/fuori schermo orizzontalmente di molto, lo salto
    return true;
  }

  function gap(a0, a1, b0, b1) { // distanza tra due intervalli (0 se si sovrappongono)
    if (a1 < b0) return b0 - a1;
    if (b1 < a0) return a0 - b1;
    return 0;
  }

  function olap(a0, a1, b0, b1) { return Math.min(a1, b1) - Math.max(a0, b0); }

  function score(c, r, dir) {
    var ccx = (c.left + c.right) / 2, ccy = (c.top + c.bottom) / 2;
    var rcx = (r.left + r.right) / 2, rcy = (r.top + r.bottom) / 2;
    var prim, sec;
    if (dir === 'ArrowRight') { if (rcx <= ccx + 2) return -1; prim = Math.max(0, r.left - c.right); sec = gap(c.top, c.bottom, r.top, r.bottom) + Math.abs(rcy - ccy) * 0.25; }
    else if (dir === 'ArrowLeft') { if (rcx >= ccx - 2) return -1; prim = Math.max(0, c.left - r.right); sec = gap(c.top, c.bottom, r.top, r.bottom) + Math.abs(rcy - ccy) * 0.25; }
    else if (dir === 'ArrowDown') { if (rcy <= ccy + 2) return -1; prim = Math.max(0, r.top - c.bottom); sec = gap(c.left, c.right, r.left, r.right) + Math.abs(rcx - ccx) * 0.25; }
    else { if (rcy >= ccy - 2) return -1; prim = Math.max(0, c.top - r.bottom); sec = gap(c.left, c.right, r.left, r.right) + Math.abs(rcx - ccx) * 0.25; }
    return prim + sec * 2.5;
  }

  function focusEl(e) {
    try { e.focus({ preventScroll: true }); } catch (x) { e.focus(); }
    try { e.scrollIntoView({ block: 'center', inline: 'center', behavior: 'auto' }); } catch (x) {}
  }

  function move(dir) {
    var cur = deepActive();
    var all = collect(document, []).filter(usable);
    if (!all.length) return false;
    if (!cur || cur === document.body || cur === document.documentElement || !cur.getBoundingClientRect) {
      // niente a fuoco: il primo elemento visibile in alto
      var vis = all.filter(function (e) { var r = e.getBoundingClientRect(); return r.bottom > 0 && r.top < innerHeight && r.right > 0 && r.left < innerWidth; });
      var pool = vis.length ? vis : all;
      pool.sort(function (a, b) { var ra = a.getBoundingClientRect(), rb = b.getBoundingClientRect(); return (ra.top - rb.top) || (ra.left - rb.left); });
      focusEl(pool[0]);
      return true;
    }
    var c = cur.getBoundingClientRect(), best = null, bs = Infinity, fb = null, fs = Infinity;
    var horiz = (dir === 'ArrowLeft' || dir === 'ArrowRight'), mates = 0;
    for (var i = 0; i < all.length; i++) {
      var e = all[i];
      if (e === cur || cur.contains(e) || e.contains(cur)) continue;
      var r = e.getBoundingClientRect();
      if (horiz && olap(c.top, c.bottom, r.top, r.bottom) > 8) mates++;
      var s = score(c, r, dir);
      if (s < 0) continue;
      var ov = horiz ? olap(c.top, c.bottom, r.top, r.bottom) > 8 : olap(c.left, c.right, r.left, r.right) > 8;
      if (ov) { if (s < bs) { bs = s; best = e; } }
      else if (s < fs) { fs = s; fb = e; }
    }
    // verticale: va bene anche un'altra colonna. Orizzontale: solo se l'elemento e' da solo nella sua riga
    // (es. voce del menu laterale -> contenuto); a fine riga resta fermo.
    if (!best && (!horiz || mates === 0)) best = fb;
    if (best) { focusEl(best); return true; }
    if (horiz) return true;
    // niente in quella direzione: scorri la pagina (carica altro contenuto) e riprova la prossima volta
    var sc = scroller(cur);
    if (dir === 'ArrowDown') sc.scrollBy(0, 400);
    else if (dir === 'ArrowUp') sc.scrollBy(0, -400);
    return true;
  }

  function scroller(e) {
    while (e && e !== document.body) {
      if (e.nodeType === 1) {
        var cs = getComputedStyle(e);
        if (/(auto|scroll)/.test(cs.overflowY) && e.scrollHeight > e.clientHeight + 4) return e;
      }
      e = e.parentNode || (e.getRootNode && e.getRootNode().host);
    }
    return window;
  }

  function isText(e) {
    return e && (e.tagName === 'TEXTAREA' || e.isContentEditable ||
      (e.tagName === 'INPUT' && /^(text|search|email|password|url|tel|number)$/.test(e.type || 'text')));
  }

  window.addEventListener('keydown', function (ev) {
    if (ev.ctrlKey || ev.altKey || ev.metaKey) return;
    var k = ev.key, cur = deepActive();
    if (k === 'ArrowLeft' || k === 'ArrowRight') {
      if (isText(cur) && cur.value !== undefined && cur.value.length) return; // muovi il cursore nel testo
    }
    if (k === 'ArrowLeft' || k === 'ArrowRight' || k === 'ArrowUp' || k === 'ArrowDown') {
      ev.preventDefault(); ev.stopPropagation();
      move(k);
    } else if (k === 'Enter' && cur && !isText(cur)) {
      if (!/^(A|BUTTON|SUMMARY|SELECT)$/.test(cur.tagName) && !(cur.tagName === 'INPUT')) {
        ev.preventDefault(); cur.click();
      }
    }
  }, true);

  // ---- comandi multimediali dai tasti del telecomando (chiamati da Java)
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

  // ---- avvisa l'app quando la musica parte/si ferma (serve a tenerla viva in sottofondo)
  function report(ev) {
    var t = ev.target;
    if (!t || (t.tagName !== 'AUDIO' && t.tagName !== 'VIDEO')) return;
    var any = false, ms = document.querySelectorAll('audio,video');
    for (var i = 0; i < ms.length; i++) if (!ms[i].paused && !ms[i].ended) any = true;
    try { window.TVBridge && TVBridge.playing(any); } catch (x) {}
  }
  ['play', 'playing', 'pause', 'ended', 'emptied'].forEach(function (n) {
    document.addEventListener(n, report, true);
  });
})();
