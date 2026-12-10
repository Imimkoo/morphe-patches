// ==UserScript==
// @name         Ibrahim Smart Buffer Controller
// @namespace    ibrahim.video.buffer
// @version      1.1.0
// @description  Bounded forward-buffer controller for MediaSource-based web video players.
// @match        *://*/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(() => {
  'use strict';

  const KEY = '__IBRAHIM_SMART_BUFFER_110__';
  if (window[KEY]) return;
  window[KEY] = true;

  const STORE = 'IBRAHIM_SMART_BUFFER_CONFIG_V1';
  const DEFAULTS = { enabled: true, target: 3, resume: 2, seekTarget: 1, stability: 0, maxQueueMB: 12 };
  const read = () => {
    try { return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(STORE) || '{}') }; }
    catch (_) { return { ...DEFAULTS }; }
  };
  let cfg = read();
  const save = () => { try { localStorage.setItem(STORE, JSON.stringify(cfg)); } catch (_) {} };

  const NativeMS = window.MediaSource;
  const NativeMMS = window.ManagedMediaSource;
  const SB = window.SourceBuffer;
  const originalAppend = SB && SB.prototype.appendBuffer;
  const urls = new WeakMap();
  const meta = new WeakMap();
  const queues = new WeakMap();
  const holds = new WeakMap();
  const seekTimes = new WeakMap();
  const sourceBuffers = new Set();
  const videos = new Set();
  let queuedBytes = 0, appendedBytes = 0, bypassed = 0, codec = 'غير معروف';
  let host, panel, chip, status, bufferInfo, queueInfo, codecInfo, dataInfo;

  const bytesOf = x => x instanceof ArrayBuffer ? x.byteLength :
    ArrayBuffer.isView(x) ? x.byteLength : 0;
  const clone = x => {
    if (x instanceof ArrayBuffer) return x.slice(0);
    if (ArrayBuffer.isView(x)) {
      const a = new Uint8Array(x.buffer, x.byteOffset, x.byteLength).slice();
      if (x instanceof DataView) return new DataView(a.buffer);
      try { return new x.constructor(a.buffer); } catch (_) { return a; }
    }
    return x;
  };
  const queueOf = sb => {
    let q = queues.get(sb);
    if (!q) { q = []; queues.set(sb, q); }
    return q;
  };
  const maxQueue = () => Math.max(1, Number(cfg.maxQueueMB) || 12) * 1048576;

  function scanVideos() {
    document.querySelectorAll('video').forEach(v => videos.add(v));
    for (const v of [...videos]) if (!v.isConnected) videos.delete(v);
    return [...videos];
  }
  function videoFor(ms) {
    const u = urls.get(ms);
    return scanVideos().find(v => v.srcObject === ms || (u && (v.currentSrc === u || v.src === u))) || null;
  }
  function ahead(v) {
    if (!v) return 0;
    const t = v.currentTime;
    try {
      for (let i = 0; i < v.buffered.length; i++) {
        const s = v.buffered.start(i), e = v.buffered.end(i);
        if (t >= s - .35 && t <= e + .35) return Math.max(0, e - t);
      }
    } catch (_) {}
    return 0;
  }
  function targetFor(v) {
    const sinceSeek = v ? Date.now() - (seekTimes.get(v) || 0) : Infinity;
    if (cfg.stability > 0 && sinceSeek < cfg.stability * 1000)
      return Math.min(Number(cfg.seekTarget) || 1, Number(cfg.target) || 3);
    return Math.max(.5, Number(cfg.target) || 3);
  }
  function shouldHold(v) {
    if (!cfg.enabled || !v) return false;
    const n = ahead(v), target = targetFor(v);
    const resume = Math.min(Number(cfg.resume) || 2, target);
    let held = holds.get(v) === true;
    if (!held && n >= target) held = true;
    else if (held && n <= resume) held = false;
    holds.set(v, held);
    return held;
  }
  function fmt(n) {
    if (!n) return '0 B';
    const u = ['B', 'KB', 'MB', 'GB']; let i = 0;
    while (n >= 1024 && i < 3) { n /= 1024; i++; }
    return n.toFixed(i ? 1 : 0) + ' ' + u[i];
  }
  function refresh() {
    const v = scanVideos().find(x => !x.paused && !x.ended) || scanVideos()[0];
    if (!v || !chip) return;
    const n = ahead(v), held = shouldHold(v);
    chip.textContent = 'إبراهيم · ' + n.toFixed(1) + 's';
    status.textContent = 'الحالة: ' + (!cfg.enabled ? 'متوقف' : held ? 'تعليق إدخال المقاطع' : 'إدخال مسموح');
    bufferInfo.textContent = 'البفر: ' + n.toFixed(1) + 's / الهدف ' + targetFor(v).toFixed(1) + 's';
    queueInfo.textContent = 'المقاطع المؤجلة: ' + fmt(queuedBytes);
    codecInfo.textContent = 'الترميز المعلن: ' + codec;
    dataInfo.textContent = 'البيانات المضافة: ' + fmt(appendedBytes) + ' · تجاوزات حد الذاكرة: ' + bypassed;
  }
  function process(sb) {
    const q = queueOf(sb);
    if (!q.length || sb.updating) return;
    const m = meta.get(sb), v = m && videoFor(m.ms);
    if (cfg.enabled && v && shouldHold(v)) return;
    const item = q.shift();
    queuedBytes = Math.max(0, queuedBytes - item.size);
    try {
      originalAppend.call(sb, item.data);
      appendedBytes += item.size;
    } catch (e) {
      q.unshift(item); queuedBytes += item.size;
      if (e && e.name !== 'QuotaExceededError' && e.name !== 'InvalidStateError')
        console.warn('[Ibrahim Buffer] append failed', e);
    }
    refresh();
  }
  function trackMS(ctor) {
    if (!ctor || !ctor.prototype || !ctor.prototype.addSourceBuffer) return;
    const p = ctor.prototype, original = p.addSourceBuffer;
    if (original.__ibrahimWrapped) return;
    const wrapped = function(type) {
      const sb = original.call(this, type);
      meta.set(sb, { ms: this, type: String(type || '') });
      sourceBuffers.add(sb);
      const m = String(type || '').match(/codecs\s*=\s*["']?([^"';]+)/i);
      if (m) codec = m[1].trim();
      sb.addEventListener('updateend', () => { process(sb); refresh(); });
      return sb;
    };
    wrapped.__ibrahimWrapped = true;
    p.addSourceBuffer = wrapped;
  }

  if (originalAppend) {
    const p = SB.prototype;
    p.appendBuffer = function(data) {
      const m = meta.get(this), v = m && videoFor(m.ms);
      if (!cfg.enabled || !m || !v || this.updating) {
        const result = originalAppend.call(this, data);
        appendedBytes += bytesOf(data);
        return result;
      }
      const q = queueOf(this), held = shouldHold(v);
      if (held || q.length) {
        const size = bytesOf(data);
        if (queuedBytes + size <= maxQueue()) {
          q.push({ data: clone(data), size });
          queuedBytes += size;
          // If the queue was already waiting and playback has resumed, start it now.
          process(this);
          refresh();
          return;
        }
        // Never grow memory without bound. Let the player continue rather than deadlock.
        bypassed++;
      }
      const result = originalAppend.call(this, data);
      appendedBytes += bytesOf(data);
      refresh();
      return result;
    };
  }

  if (window.URL && URL.createObjectURL) {
    const create = URL.createObjectURL;
    URL.createObjectURL = function(obj) {
      const u = create.call(this, obj);
      if ((NativeMS && obj instanceof NativeMS) || (NativeMMS && obj instanceof NativeMMS)) urls.set(obj, u);
      return u;
    };
  }
  trackMS(NativeMS);
  trackMS(NativeMMS);

  function node(tag, style, text) {
    const n = document.createElement(tag);
    Object.assign(n.style, style || {});
    if (text) n.textContent = text;
    return n;
  }
  function slider(label, key, min, max, step, unit) {
    const wrap = node('label', { display: 'block', margin: '9px 0', fontSize: '12px', color: '#e5e7eb' });
    const line = node('div', { display: 'flex', justifyContent: 'space-between', marginBottom: '4px' });
    const name = node('span', {}, label), val = node('b', { color: '#7dd3fc' }, cfg[key] + unit);
    const input = node('input', { width: '100%', accentColor: '#38bdf8' });
    input.type = 'range'; input.min = min; input.max = max; input.step = step; input.value = cfg[key];
    input.addEventListener('input', () => {
      cfg[key] = Number(input.value); val.textContent = cfg[key] + unit; save(); refresh();
    });
    line.append(name, val); wrap.append(line, input); return wrap;
  }
  function buildUI() {
    if (host || !document.documentElement) return;
    host = document.createElement('div');
    const shadow = host.attachShadow ? host.attachShadow({ mode: 'closed' }) : host;
    const root = node('div', { position: 'fixed', right: '12px', bottom: '14px', zIndex: '2147483647', direction: 'rtl', fontFamily: 'Arial,sans-serif' });
    chip = node('button', { border: '1px solid #38bdf8', background: '#0b1728', color: '#7dd3fc', borderRadius: '9px', padding: '7px 10px', fontWeight: 'bold' }, 'إبراهيم');
    chip.type = 'button';
    panel = node('section', { display: 'none', width: 'min(290px,calc(100vw - 28px))', boxSizing: 'border-box', padding: '12px', marginBottom: '7px', borderRadius: '12px', background: 'rgba(10,16,27,.97)', border: '1px solid #334155', color: '#f8fafc', boxShadow: '0 8px 30px #0009' });
    const head = node('div', { display: 'flex', justifyContent: 'space-between', marginBottom: '8px' });
    head.append(node('b', {}, 'إعدادات إبراهيم للفيديو'));
    const close = node('button', { background: 'transparent', color: 'white', border: '0' }, '×');
    close.onclick = () => panel.style.display = 'none'; head.append(close);
    const enabledRow = node('label', { display: 'block', fontSize: '12px', margin: '8px 0' });
    const enabled = node('input'); enabled.type = 'checkbox'; enabled.checked = cfg.enabled;
    enabled.onchange = () => { cfg.enabled = enabled.checked; save(); refresh(); };
    enabledRow.append(enabled, document.createTextNode(' تفعيل التحكم'));
    status = node('div', { fontSize: '11px', margin: '5px 0', color: '#93c5fd' });
    bufferInfo = node('div', { fontSize: '12px', margin: '5px 0' });
    queueInfo = node('div', { fontSize: '11px', margin: '5px 0' });
    codecInfo = node('div', { fontSize: '11px', margin: '5px 0' });
    dataInfo = node('div', { fontSize: '11px', margin: '5px 0 10px' });
    panel.append(head, enabledRow, status, bufferInfo, queueInfo, codecInfo, dataInfo,
      slider('هدف البفر', 'target', .5, 20, .5, ' ث'),
      slider('حد الاستئناف', 'resume', .5, 19, .5, ' ث'),
      slider('هدف مؤقت بعد التنقل', 'seekTarget', .5, 5, .5, ' ث'),
      slider('مدة الاستقرار (0 = إيقاف)', 'stability', 0, 180, 5, ' ث'),
      node('p', { fontSize: '10px', color: '#94a3b8', lineHeight: '1.5' }, 'هذه الطبقة تتحكم في إدخال المقاطع إلى مشغلات MediaSource فقط. لا تتحكم في التنزيل الشبكي أو المشغلات الأصلية المغلقة.'));
    chip.onclick = () => { panel.style.display = panel.style.display === 'none' ? 'block' : 'none'; refresh(); };
    root.append(panel, chip); shadow.append(root); document.documentElement.append(host);
  }

  function scan() {
    scanVideos().forEach(v => {
      if (v.__ibrahimBufferEvents) return;
      try { Object.defineProperty(v, '__ibrahimBufferEvents', { value: true }); } catch (_) {}
      v.addEventListener('timeupdate', () => {
        for (const sb of sourceBuffers) process(sb);
        refresh();
      }, { passive: true });
      v.addEventListener('seeking', () => { seekTimes.set(v, Date.now()); holds.set(v, false); refresh(); }, { passive: true });
      v.addEventListener('loadedmetadata', refresh, { passive: true });
    });
    buildUI(); refresh();
  }
  const observer = new MutationObserver(scan);
  const start = () => { if (document.documentElement) observer.observe(document.documentElement, { childList: true, subtree: true }); scan(); };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
  window.addEventListener('pageshow', scan);
  window.addEventListener('popstate', scan);
  setInterval(scan, 1500);
  console.info('[Ibrahim Buffer] v1.1.0 loaded; MediaSource:', !!originalAppend);
})();
