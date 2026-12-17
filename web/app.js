(() => {
  'use strict';

  /* ---------------- Config ---------------- */
  const SYSTEMS = [
    { id: 'dec', radix: 10, name: 'Десятичная',        short: '10', meta: '#140c02' },
    { id: 'bin', radix: 2,  name: 'Двоичная',          short: '2',  meta: '#010a04' },
    { id: 'hex', radix: 16, name: 'Шестнадцатеричная', short: '16', meta: '#060316' },
    { id: 'rom', radix: 0,  name: 'Римская',           short: 'IV', meta: '#2a040a' },
  ];
  const SCOPES = [
    { title: 'До конца дня',    label: 'День'  },
    { title: 'До конца месяца', label: 'Месяц' },
    { title: 'До конца года',   label: 'Год'   },
  ];
  const REDUCED = matchMedia('(prefers-reduced-motion: reduce)').matches;

  const store = {
    get(k, d) { try { const v = localStorage.getItem('dayleft.' + k); return v === null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem('dayleft.' + k, JSON.stringify(v)); } catch { /* ignore */ } },
  };

  const state = {
    sys: clampInt(store.get('sys', 0), 0, SYSTEMS.length - 1),
    scope: clampInt(store.get('scope', 0), 0, SCOPES.length - 1),
    quote: 0,
  };
  function clampInt(v, lo, hi) { v = Number.isInteger(v) ? v : lo; return Math.min(hi, Math.max(lo, v)); }

  const $ = (id) => document.getElementById(id);
  const el = {
    timer: $('timer'), scopeTitle: $('scopeTitle'), baseName: $('baseName'), progress: $('progress'),
    panel: $('panel'), handle: $('handle'), segSystem: $('segSystem'), segScope: $('segScope'),
    quoteView: $('quoteView'), quoteCount: $('quoteCount'), prevQ: $('prevQ'), nextQ: $('nextQ'),
    ripples: $('ripples'), canvas: $('ouro'),
    metaTheme: document.querySelector('meta[name="theme-color"]'),
  };

  /* ---------------- Number formatting ---------------- */
  const ROMAN = [[1000,'M'],[900,'CM'],[500,'D'],[400,'CD'],[100,'C'],[90,'XC'],[50,'L'],[40,'XL'],[10,'X'],[9,'IX'],[5,'V'],[4,'IV'],[1,'I']];
  function toRoman(n) {
    if (n === 0) return 'N'; // nulla
    let s = '';
    for (const [v, r] of ROMAN) while (n >= v) { s += r; n -= v; }
    return s;
  }
  function fmt(n, max, sys) {
    if (sys.radix === 0) return toRoman(n);
    const width = max.toString(sys.radix).length;
    return n.toString(sys.radix).toUpperCase().padStart(width, '0');
  }

  /* ---------------- Time math ---------------- */
  function bounds(now, scope) {
    const y = now.getFullYear(), m = now.getMonth(), d = now.getDate();
    if (scope === 0) return [new Date(y, m, d), new Date(y, m, d + 1)];
    if (scope === 1) return [new Date(y, m, 1), new Date(y, m + 1, 1)];
    return [new Date(y, 0, 1), new Date(y + 1, 0, 1)];
  }
  function compute(now) {
    const [start, end] = bounds(now, state.scope);
    const sec = Math.max(0, Math.floor((end - now) / 1000));
    const d = Math.floor(sec / 86400), h = Math.floor((sec % 86400) / 3600);
    const m = Math.floor((sec % 3600) / 60), s = sec % 60;
    const sys = SYSTEMS[state.sys];
    let parts;
    if (state.scope === 0) {
      parts = [
        { v: Math.floor(sec / 3600), max: 24, lbl: 'ч' },
        { v: m, max: 59, lbl: 'мин' },
        { v: s, max: 59, lbl: 'с' },
      ];
    } else {
      parts = [
        { v: d, max: state.scope === 1 ? 31 : 366, lbl: 'дн' },
        { v: h, max: 23, lbl: 'ч' },
        { v: m, max: 59, lbl: 'мин' },
        { v: s, max: 59, lbl: 's'.replace('s', 'с') },
      ];
    }
    parts.forEach((p) => { p.text = fmt(p.v, p.max, sys); });
    return { parts, elapsed: (now - start) / (end - start) };
  }

  /* ---------------- Timer rendering with rolling digits ---------------- */
  let groups = [];
  let renderedFirst = false;
  let lastSig = '';

  function buildGroups(parts) {
    el.timer.textContent = '';
    groups = parts.map((p) => {
      const g = document.createElement('div'); g.className = 'group';
      const digits = document.createElement('div'); digits.className = 'digits';
      const lbl = document.createElement('div'); lbl.className = 'lbl'; lbl.textContent = p.lbl;
      g.append(digits, lbl); el.timer.appendChild(g);
      return { el: g, digits, slots: [] };
    });
  }
  function setSlot(slot, ch, animate) {
    if (slot.ch === ch) return;
    slot.ch = ch;
    const span = document.createElement('span');
    span.className = 'ch' + (animate ? ' in' : ''); span.textContent = ch;
    if (slot.cur) {
      const old = slot.cur;
      if (animate) {
        old.className = 'ch out';
        old.addEventListener('animationend', () => old.remove(), { once: true });
        setTimeout(() => old.remove(), 600);
      } else old.remove();
    }
    slot.el.appendChild(span); slot.cur = span;
  }
  function setGroup(g, text, animate) {
    while (g.slots.length < text.length) {
      const s = document.createElement('span'); s.className = 'slot';
      g.digits.appendChild(s); g.slots.push({ el: s, cur: null, ch: null });
    }
    while (g.slots.length > text.length) g.slots.pop().el.remove();
    for (let i = 0; i < text.length; i++) setSlot(g.slots[i], text[i], animate);
  }
  function renderTimer(data, force) {
    const sig = state.sys + ':' + state.scope + ':' + data.parts.length;
    if (sig !== lastSig) { buildGroups(data.parts); lastSig = sig; }
    const animate = renderedFirst && !REDUCED;
    data.parts.forEach((p, i) => setGroup(groups[i], p.text, animate));
    const lenSig = data.parts.map((p) => p.text.length).join(',');
    if (force || lenSig !== renderTimer.lenSig) { renderTimer.lenSig = lenSig; fit(); }
    renderedFirst = true;
  }
  renderTimer.lenSig = '';

  /** Scale the timer so that it fits its column; wrap into rows when one row would be too small. */
  function fit() {
    const t = el.timer;
    t.style.fontSize = ''; t.style.flexWrap = ''; t.classList.remove('wrap');
    const avail = t.parentElement.clientWidth * 0.94;
    if (!avail || !groups.length) return;
    const base = parseFloat(getComputedStyle(t).fontSize);
    const gap = parseFloat(getComputedStyle(t).columnGap) || 0;
    const widths = groups.map((g) => g.el.getBoundingClientRect().width);
    const total = widths.reduce((a, b) => a + b, 0) + gap * (widths.length - 1);
    const rowScale = avail / total;
    if (rowScale >= 0.6) {
      t.style.flexWrap = 'nowrap';
      if (rowScale < 1) t.style.fontSize = base * rowScale + 'px';
    } else {
      t.classList.add('wrap');
      const widest = Math.max(...widths);
      if (widest > avail) t.style.fontSize = base * avail / widest + 'px';
    }
  }

  function tick() {
    const data = compute(new Date());
    renderTimer(data, false);
    el.progress.textContent = 'Прошло ' + (data.elapsed * 100).toFixed(state.scope === 0 ? 3 : 4) + ' %';
    progressFraction = data.elapsed;
  }
  let progressFraction = 0;

  /* ---------------- Systems / scopes ---------------- */
  function buildSegments() {
    SYSTEMS.forEach((s, i) => {
      const b = document.createElement('button'); b.type = 'button'; b.textContent = s.short; b.title = s.name;
      b.addEventListener('click', () => applySystem(i, true)); el.segSystem.appendChild(b);
    });
    SCOPES.forEach((s, i) => {
      const b = document.createElement('button'); b.type = 'button'; b.textContent = s.label;
      b.addEventListener('click', () => applyScope(i)); el.segScope.appendChild(b);
    });
  }
  function applySystem(i, flash) {
    state.sys = i; store.set('sys', i);
    const sys = SYSTEMS[i];
    document.documentElement.dataset.theme = sys.id;
    el.metaTheme.setAttribute('content', sys.meta);
    el.baseName.textContent = sys.name + ' · ' + (sys.radix ? 'основание ' + sys.radix : 'I V X L C D M');
    if (flash) { el.baseName.classList.remove('flash'); void el.baseName.offsetWidth; el.baseName.classList.add('flash'); }
    [...el.segSystem.children].forEach((b, k) => b.setAttribute('aria-pressed', String(k === i)));
    // re-render with a rolling transition for every digit
    renderedFirst = renderedFirst && flash;
    lastSig = ''; tick(); fit();
    renderedFirst = true;
  }
  function applyScope(i) {
    state.scope = i; store.set('scope', i);
    el.scopeTitle.textContent = SCOPES[i].title;
    [...el.segScope.children].forEach((b, k) => b.setAttribute('aria-pressed', String(k === i)));
    lastSig = ''; tick(); fit();
  }

  /* ---------------- Tap: cycle system + ripple + ouroboros pulse ---------------- */
  function ripple(x, y) {
    const r = document.createElement('span'); r.className = 'ripple';
    const R = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y)) * 2;
    r.style.left = x + 'px'; r.style.top = y + 'px'; r.style.setProperty('--r', R + 'px');
    el.ripples.appendChild(r);
    r.addEventListener('animationend', () => r.remove(), { once: true });
    setTimeout(() => r.remove(), 1500);
  }
  function onTap(x, y) {
    ripple(x, y);
    ouro.kick();
    if (navigator.vibrate) { try { navigator.vibrate(10); } catch { /* ignore */ } }
    applySystem((state.sys + 1) % SYSTEMS.length, true);
  }
  document.addEventListener('pointerdown', (e) => {
    if (e.target.closest('[data-nocycle]')) return;
    if (isPhoneLayout() && el.panel.classList.contains('open')) { setSheet(false); return; }
    onTap(e.clientX, e.clientY);
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowRight') nextQuote(1);
    else if (e.key === 'ArrowLeft') nextQuote(-1);
    else if ((e.key === ' ' || e.key === 'Enter') && !e.target.closest('button')) { e.preventDefault(); onTap(innerWidth / 2, innerHeight / 2); }
  });

  /* ---------------- Bottom sheet (phone) ---------------- */
  const wideMQ = matchMedia('(min-width: 768px) and (min-height: 520px)');
  function isPhoneLayout() { return !wideMQ.matches; }
  function setSheet(open) {
    el.panel.classList.toggle('open', open);
    el.handle.setAttribute('aria-expanded', String(open));
    syncInert();
  }
  function syncInert() {
    const hidden = isPhoneLayout() && !el.panel.classList.contains('open');
    $('panelBody').inert = hidden;
  }
  (function initHandle() {
    let y0 = null, moved = false;
    el.handle.addEventListener('pointerdown', (e) => { y0 = e.clientY; moved = false; el.handle.setPointerCapture(e.pointerId); });
    el.handle.addEventListener('pointermove', (e) => {
      if (y0 === null) return;
      const dy = e.clientY - y0;
      if (dy < -24) { setSheet(true); moved = true; y0 = null; }
      else if (dy > 24) { setSheet(false); moved = true; y0 = null; }
    });
    el.handle.addEventListener('pointerup', () => { if (y0 !== null && !moved) setSheet(!el.panel.classList.contains('open')); y0 = null; });
    el.handle.addEventListener('pointercancel', () => { y0 = null; });
  })();
  wideMQ.addEventListener('change', () => { setSheet(false); syncInert(); fit(); });

  /* ---------------- Quotes ---------------- */
  let quotes = [{ author: 'DayLeft', text: 'Не удалось загрузить quotes.json.' }];
  let dirLast = 1;
  function esc(s) { return String(s); }
  function showQuote(dir) {
    const q = quotes[state.quote];
    const box = document.createElement('blockquote');
    box.className = 'quote ' + (dir >= 0 ? 'from-right' : 'from-left');
    const p = document.createElement('p'); p.className = 'quote-text';
    const words = esc(q.text).split(/\s+/);
    words.forEach((w, i) => {
      const s = document.createElement('span'); s.className = 'w'; s.style.setProperty('--i', i); s.textContent = w;
      p.appendChild(s); if (i < words.length - 1) p.appendChild(document.createTextNode(' '));
    });
    const a = document.createElement('footer'); a.className = 'quote-author';
    a.style.setProperty('--author-delay', Math.min(1.4, 0.15 + words.length * 0.032) + 's');
    a.textContent = q.author;
    box.append(p, a);
    el.quoteView.textContent = ''; el.quoteView.appendChild(box);
    el.quoteCount.textContent = (state.quote + 1) + ' / ' + quotes.length;
  }
  function nextQuote(step) {
    if (!quotes.length) return;
    state.quote = (state.quote + step + quotes.length) % quotes.length;
    dirLast = step; showQuote(step);
  }
  (function initQuoteNav() {
    el.prevQ.addEventListener('click', () => nextQuote(-1));
    el.nextQ.addEventListener('click', () => nextQuote(1));
    let x0 = null, y0 = null;
    el.quoteView.addEventListener('pointerdown', (e) => { x0 = e.clientX; y0 = e.clientY; });
    const end = (e) => {
      if (x0 === null) return;
      const dx = e.clientX - x0, dy = e.clientY - y0; x0 = y0 = null;
      if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.2) nextQuote(dx < 0 ? 1 : -1);
    };
    el.quoteView.addEventListener('pointerup', end);
    el.quoteView.addEventListener('pointercancel', () => { x0 = y0 = null; });
  })();
  async function loadQuotes() {
    try {
      const res = await fetch('quotes.json', { cache: 'no-cache' });
      const data = await res.json();
      const list = Array.isArray(data) ? data.filter((q) => q && typeof q.text === 'string' && typeof q.author === 'string') : [];
      if (list.length) {
        quotes = list;
        const day = Math.floor(Date.now() / 86400000);
        state.quote = day % quotes.length; // a different quote each day
      }
    } catch { /* keep fallback */ }
    showQuote(1);
  }

  /* ---------------- Ouroboros (canvas) ---------------- */
  const ouro = (() => {
    const cv = el.canvas, ctx = cv.getContext('2d');
    let size = 0, dpr = 1, rot = 0, boost = 0, pulse = 0, last = 0, time = 0;
    const root = document.documentElement;
    const BASE = REDUCED ? 0.08 : 0.35;

    function rgb(str) {
      str = (str || '').trim();
      if (str[0] === '#') {
        let h = str.slice(1); if (h.length === 3) h = h.replace(/./g, '$&$&');
        const n = parseInt(h, 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
      }
      const m = str.match(/[\d.]+/g); return m ? [+m[0], +m[1], +m[2]] : [255, 255, 255];
    }
    const mix = (a, b, t) => `rgb(${(a[0] + (b[0] - a[0]) * t) | 0},${(a[1] + (b[1] - a[1]) * t) | 0},${(a[2] + (b[2] - a[2]) * t) | 0})`;

    function resize() {
      const r = cv.getBoundingClientRect();
      dpr = Math.min(2, window.devicePixelRatio || 1);
      size = r.width;
      cv.width = Math.round(r.width * dpr); cv.height = Math.round(r.height * dpr);
    }

    function draw() {
      const cs = getComputedStyle(root);
      const acc = rgb(cs.getPropertyValue('--accent')), acc2 = rgb(cs.getPropertyValue('--accent2')), bg = rgb(cs.getPropertyValue('--bg'));
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, size, size);
      const R = size * 0.34, maxD = size * 0.115, N = 120, span = Math.PI * 2 * 0.93;
      ctx.save();
      ctx.translate(size / 2, size / 2);
      const sc = 1 + 0.07 * pulse; ctx.scale(sc, sc);

      // elapsed-progress track inside the ring
      const tr = R - maxD * 1.15;
      ctx.lineCap = 'round'; ctx.lineWidth = Math.max(2, size * 0.012);
      ctx.strokeStyle = mix(acc, bg, 0.82); ctx.beginPath(); ctx.arc(0, 0, tr, 0, Math.PI * 2); ctx.stroke();
      ctx.strokeStyle = mix(acc, acc, 0); ctx.globalAlpha = 0.9;
      ctx.beginPath(); ctx.arc(0, 0, tr, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * progressFraction); ctx.stroke();
      ctx.globalAlpha = 1;

      // body: tapering dots from the tail (u=0) to the head (u=1)
      ctx.shadowColor = mix(acc, acc, 0); ctx.shadowBlur = size * 0.035 * (1 + pulse * 1.5);
      for (let i = 0; i <= N; i++) {
        const u = i / N, a = rot + u * span;
        const wob = 1 + 0.1 * Math.sin(u * 20 - time * 3);
        const d = maxD * (0.16 + 0.84 * Math.pow(u, 0.55)) * wob;
        ctx.fillStyle = mix(acc2, acc, u);
        ctx.beginPath(); ctx.arc(R * Math.cos(a), R * Math.sin(a), d / 2, 0, Math.PI * 2); ctx.fill();
      }
      ctx.shadowBlur = 0;
      // scale marks
      ctx.fillStyle = mix(bg, bg, 0); ctx.globalAlpha = 0.3;
      for (let i = 6; i < N; i += 4) {
        const u = i / N, a = rot + u * span, d = maxD * (0.16 + 0.84 * Math.pow(u, 0.55));
        ctx.beginPath(); ctx.arc(R * Math.cos(a), R * Math.sin(a), d * 0.14, 0, Math.PI * 2); ctx.fill();
      }
      ctx.globalAlpha = 1;

      // head
      const ah = rot + span + 0.02;
      ctx.save();
      ctx.translate(R * Math.cos(ah), R * Math.sin(ah)); ctx.rotate(ah + Math.PI / 2);
      ctx.fillStyle = mix(acc, acc, 0);
      ctx.beginPath(); ctx.ellipse(maxD * 0.25, 0, maxD * 0.82, maxD * 0.58, 0, 0, Math.PI * 2); ctx.fill();
      ctx.fillStyle = mix(bg, bg, 0);
      ctx.beginPath(); ctx.arc(maxD * 0.3, -maxD * 0.22, maxD * 0.11, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
      ctx.restore();
    }

    function frame(t) {
      requestAnimationFrame(frame);
      if (document.hidden) { last = t; return; }
      const dt = Math.min(0.05, (t - last) / 1000 || 0); last = t; time += dt;
      boost *= Math.exp(-dt * 2.2); pulse *= Math.exp(-dt * 3.2);
      rot += (BASE + boost) * dt;
      if (size) draw();
    }
    new ResizeObserver(() => { resize(); fit(); }).observe(cv);
    resize(); requestAnimationFrame(frame);
    return { kick() { boost += REDUCED ? 1.5 : 5.5; pulse = 1; } };
  })();

  /* ---------------- Init ---------------- */
  buildSegments();
  applyScope(state.scope);
  applySystem(state.sys, false);
  setInterval(tick, 200);
  window.addEventListener('resize', fit);
  syncInert();
  loadQuotes();

  if ('serviceWorker' in navigator && location.protocol.startsWith('http')) {
    window.addEventListener('load', () => navigator.serviceWorker.register('sw.js').catch(() => {}));
  }
})();
