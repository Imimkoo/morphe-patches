// ==UserScript==
// @name         Ibrahim YouTube Load Control
// @namespace    ibrahim.youtube.loadcontrol
// @version      2.0.0
// @description  Ports Ibrahim's working app load-control policy to YouTube Web.
// @match        https://www.youtube.com/*
// @match        https://youtube.com/*
// @match        https://m.youtube.com/*
// @run-at       document-start
// @sandbox      raw
// @inject-into  page
// @grant        none
// ==/UserScript==

(() => {
  'use strict';
  const INSTALL = '__IBRAHIM_YT_LOAD_CONTROL_200__';
  if (window[INSTALL]) return;
  window[INSTALL] = true;

  const STORE = 'IBRAHIM_YT_LOAD_CONTROL_V2';
  const DEFAULTS = { enabled: true, target: 3, resume: 2, stabilityMs: 500 };
  const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, Number.isFinite(Number(v)) ? Number(v) : lo));
  function readConfig() {
    try {
      const s = JSON.parse(localStorage.getItem(STORE) || '{}');
      const target = Math.round(clamp(s.target ?? DEFAULTS.target, 0, 120));
      return {
        enabled: typeof s.enabled === 'boolean' ? s.enabled : true,
        target,
        resume: Math.round(clamp(s.resume ?? DEFAULTS.resume, 0, target ? Math.min(60, target - 1) : 60)),
        stabilityMs: Math.round(clamp(s.stabilityMs ?? DEFAULTS.stabilityMs, 0, 10000))
      };
    } catch (_) { return { ...DEFAULTS }; }
  }
  let config = readConfig();
  const save = () => { try { localStorage.setItem(STORE, JSON.stringify(config)); } catch (_) {} };

  const nativeBuffered = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'buffered');
  const states = new WeakMap();
  const stats = { installed: false, reads: 0, syntheticReads: 0, starts: 0, releases: 0, error: '' };
  let videoId = '', host, chip, ui = {}, lastUi = 0, lastBytesRead = 0, bytesCache = 'غير متاحة للصفحة';

  function getVideoId() {
    const flexy = document.querySelector('ytd-watch-flexy[video-id]');
    if (flexy && flexy.getAttribute('video-id')) return flexy.getAttribute('video-id');
    const u = new URL(location.href);
    return u.searchParams.get('v') || (u.pathname.match(/^\/(?:shorts|embed|live)\/([^/?]+)/) || [])[1] || u.pathname;
  }
  function isPlayerVideo(v) {
    return v instanceof HTMLVideoElement && v.isConnected && !!v.closest('#movie_player, ytd-player, ytm-player, .html5-video-container, .html5-video-player');
  }
  function getState(v) {
    const id = videoId || getVideoId();
    let s = states.get(v);
    if (!s || s.id !== id) {
      s = { id, throttled: false, resumeSince: -1, lastAhead: 0 };
      states.set(v, s);
    }
    return s;
  }
  function findRange(ranges, time) {
    try {
      for (let i = 0; i < ranges.length; i++) {
        const start = ranges.start(i), end = ranges.end(i);
        if (time >= start - 0.15 && time < end) return { index: i, end, ahead: Math.max(0, end - time) };
      }
    } catch (_) {}
    return null;
  }

  // Direct port of IbrahimVideoControlButton.applyBufferPolicy() in our app.
  function applyPolicy(s, ahead, now) {
    if (!config.enabled || config.target === 0) {
      s.throttled = false; s.resumeSince = -1; return false;
    }
    const resume = Math.min(60, Math.max(0, Math.min(config.target - 1, config.resume)));
    if (s.throttled) {
      if (ahead <= resume) {
        if (s.resumeSince < 0) s.resumeSince = now;
        if (now - s.resumeSince >= config.stabilityMs) {
          s.throttled = false; s.resumeSince = -1; stats.releases++;
        }
      } else s.resumeSince = -1;
    } else if (ahead >= config.target) {
      s.throttled = true; s.resumeSince = -1; stats.starts++;
    }
    return s.throttled;
  }

  function saturatedRanges(real, activeIndex, syntheticEnd) {
    return new Proxy(real, {
      get(target, key) {
        if (key === 'end') return index => {
          const actual = Reflect.apply(target.end, target, [index]);
          return index === activeIndex ? Math.max(actual, syntheticEnd) : actual;
        };
        const value = Reflect.get(target, key, target);
        return typeof value === 'function' ? value.bind(target) : value;
      }
    });
  }

  function installHook() {
    if (!nativeBuffered || !nativeBuffered.get || !nativeBuffered.configurable) {
      stats.error = 'buffered getter unavailable or not configurable'; return false;
    }
    Object.defineProperty(HTMLMediaElement.prototype, 'buffered', {
      configurable: nativeBuffered.configurable,
      enumerable: nativeBuffered.enumerable,
      get: function ibrahimBuffered() {
        const real = Reflect.apply(nativeBuffered.get, this, []);
        if (!isPlayerVideo(this)) return real;
        stats.reads++;
        const range = findRange(real, this.currentTime);
        const ahead = range ? range.ahead : 0;
        const state = getState(this);
        state.lastAhead = ahead;
        if (!applyPolicy(state, ahead, performance.now()) || !range) return real;
        stats.syntheticReads++;
        // Same saturated signal used by the app: target + 120 seconds.
        // Only JavaScript's load-control read is changed; native playback data is untouched.
        return saturatedRanges(real, range.index, this.currentTime + config.target + 120);
      }
    });
    stats.installed = true; return true;
  }

  function resetOne(v) {
    const s = getState(v); s.throttled = false; s.resumeSince = -1;
  }
  function actualAhead(v) {
    try {
      const r = Reflect.apply(nativeBuffered.get, v, []);
      const hit = findRange(r, v.currentTime);
      return hit ? hit.ahead : 0;
    } catch (_) { return 0; }
  }
  function activeVideo() {
    const list = [...document.querySelectorAll('#movie_player video, ytd-player video, ytm-player video, .html5-video-container video, .html5-video-player video')];
    return list.find(v => !v.paused && !v.ended) || list[0] || null;
  }
  function bytesInfo() {
    if (performance.now() - lastBytesRead < 5000) return bytesCache;
    lastBytesRead = performance.now();
    try {
      const entries = performance.getEntriesByType('resource');
      let total = 0;
      for (const e of entries) if (e.name.includes('googlevideo.com/videoplayback')) total += e.transferSize || 0;
      bytesCache = total ? (total / 1048576).toFixed(2) + ' MB ظاهرة للمتصفح' : 'غير متاحة للصفحة';
      return bytesCache;
    } catch (_) { bytesCache = 'غير متاحة للصفحة'; return bytesCache; }
  }
  function render() {
    if (!chip || !ui.buffer) return;
    const v = activeVideo();
    if (!v) {
      chip.textContent = 'إبراهيم'; ui.buffer.textContent = 'البفر الفعلي: —';
      ui.state.textContent = 'الحالة: في انتظار الفيديو'; return;
    }
    const ahead = actualAhead(v), s = getState(v);
    chip.textContent = 'إبراهيم · ' + ahead.toFixed(1) + ' ث';
    ui.buffer.textContent = 'البفر الفعلي: ' + ahead.toFixed(1) + ' ث | الهدف: ' + (config.target ? config.target + ' ث' : 'بلا حد');
    ui.state.textContent = 'الحالة: ' + (!config.enabled || !config.target ? 'متوقف' : s.throttled ? 'إرسال إشارة إيقاف للمشغل' : 'السماح بالتحميل');
    ui.codec.textContent = 'الترميز: غير متاح من واجهة البفر';
    ui.data.textContent = 'البيانات المنقولة: ' + bytesInfo();
  }
  function buildUi() {
    if (host || !document.documentElement) return;
    host = document.createElement('div');
    const shadow = host.attachShadow({ mode: 'closed' });
    const style = document.createElement('style');
    style.textContent = ':host{all:initial}.dock{position:fixed;right:12px;bottom:14px;z-index:2147483647;direction:rtl;font:13px Arial;color:#f8fafc}.chip{background:#111827;color:#e5e7eb;border:1px solid #475569;border-radius:9px;padding:7px 10px}.panel{display:none;width:min(300px,calc(100vw - 24px));margin-bottom:7px;padding:12px;background:#111827;border:1px solid #475569;border-radius:12px;box-shadow:0 8px 30px #0009}.line{font-size:12px;line-height:1.5;margin:7px 0;color:#ddd}.field{display:grid;grid-template-columns:1fr 85px;gap:8px;align-items:center;margin:8px 0;font-size:12px}.field input{width:100%;box-sizing:border-box;background:#0b1220;color:white;border:1px solid #475569;border-radius:6px;padding:5px}.actions{display:flex;gap:7px}.actions button{flex:1;background:#263449;color:white;border:1px solid #475569;border-radius:7px;padding:7px}';
    const dock = document.createElement('div'); dock.className = 'dock';
    const box = document.createElement('section'); box.className = 'panel';
    const title = document.createElement('b'); title.textContent = 'إبراهيم — تحكم التحميل';
    const enabledLabel = document.createElement('label'); enabledLabel.className = 'line';
    const enabled = document.createElement('input'); enabled.type = 'checkbox'; enabled.checked = config.enabled;
    enabledLabel.append(enabled, document.createTextNode(' تفعيل التحكم'));
    const line = () => { const n = document.createElement('div'); n.className = 'line'; return n; };
    ui.buffer = line(); ui.state = line(); ui.codec = line(); ui.data = line();
    const target = document.createElement('input'); target.type = 'number'; target.min = '0'; target.max = '120'; target.value = config.target;
    const resume = document.createElement('input'); resume.type = 'number'; resume.min = '0'; resume.max = '60'; resume.value = config.resume;
    const stability = document.createElement('input'); stability.type = 'number'; stability.min = '0'; stability.max = '10000'; stability.step = '250'; stability.value = config.stabilityMs;
    const field = (label, input) => { const n = document.createElement('label'); n.className = 'field'; const t = document.createElement('span'); t.textContent = label; n.append(t, input); return n; };
    const actions = document.createElement('div'); actions.className = 'actions';
    const saveButton = document.createElement('button'); saveButton.textContent = 'حفظ';
    const copyButton = document.createElement('button'); copyButton.textContent = 'نسخ التشخيص';
    actions.append(saveButton, copyButton);
    const hint = line(); hint.textContent = 'نفس منطق التطبيق: إشارة إيقاف عند الهدف واستئناف عند الحد الأدنى بعد الثبات. لا يتم حذف البيانات التي وصلت بالفعل.';
    box.append(title, enabledLabel, ui.buffer, ui.state, field('هدف البفر (0 = بلا حد)', target), field('حد الاستئناف', resume), field('الثبات بالمللي ثانية', stability), ui.codec, ui.data, actions, hint);
    chip = document.createElement('button'); chip.className = 'chip'; chip.textContent = 'إبراهيم';
    chip.addEventListener('click', () => { box.style.display = box.style.display === 'block' ? 'none' : 'block'; render(); });
    enabled.addEventListener('change', () => { config.enabled = enabled.checked; resetAll(); save(); render(); });
    saveButton.addEventListener('click', () => {
      config.enabled = enabled.checked;
      config.target = Math.round(clamp(target.value, 0, 120));
      config.resume = Math.round(clamp(resume.value, 0, config.target ? Math.min(60, config.target - 1) : 60));
      config.stabilityMs = Math.round(clamp(stability.value, 0, 10000));
      target.value = config.target; resume.value = config.resume; stability.value = config.stabilityMs;
      resetAll(); save(); render();
    });
    copyButton.addEventListener('click', async () => {
      const v = activeVideo();
      const report = [
        'IBRAHIM YOUTUBE LOAD CONTROL 2.0.0',
        'hook=' + (stats.installed ? 'PASS' : 'FAIL'),
        'videoId=' + (videoId || 'unknown'),
        'actualBuffer=' + (v ? actualAhead(v).toFixed(3) : 'unavailable'),
        'enabled=' + config.enabled, 'target=' + config.target, 'resume=' + config.resume,
        'stabilityMs=' + config.stabilityMs, 'throttled=' + (v ? getState(v).throttled : false),
        'getterReads=' + stats.reads, 'syntheticReads=' + stats.syntheticReads,
        'throttleStarts=' + stats.starts, 'throttleReleases=' + stats.releases,
        'networkBytes=' + bytesInfo(), 'error=' + (stats.error || 'none')
      ].join('\n');
      try { await navigator.clipboard.writeText(report); copyButton.textContent = 'تم النسخ'; }
      catch (_) { copyButton.textContent = 'تعذر النسخ'; }
      setTimeout(() => { copyButton.textContent = 'نسخ التشخيص'; }, 1300);
    });
    dock.append(box, chip); shadow.append(style, dock); document.documentElement.append(host);
  }
  function resetAll() {
    document.querySelectorAll('video').forEach(v => { const s = states.get(v); if (s) { s.throttled = false; s.resumeSince = -1; } });
  }
  function refresh() {
    const now = performance.now(); if (now - lastUi < 200) return; lastUi = now;
    const nextId = getVideoId();
    if (nextId !== videoId) { videoId = nextId; resetAll(); }
    document.querySelectorAll('video').forEach(v => {
      if (v.__ibrahimLoadControl200) return;
      try { Object.defineProperty(v, '__ibrahimLoadControl200', { value: true }); } catch (_) {}
      v.addEventListener('timeupdate', render, { passive: true });
      v.addEventListener('seeking', () => resetOne(v), { passive: true });
      v.addEventListener('emptied', () => resetOne(v), { passive: true });
      v.addEventListener('loadedmetadata', () => resetOne(v), { passive: true });
    });
    if (!host) buildUi(); render();
  }

  try { if (!installHook()) console.warn('[Ibrahim Load Control] Hook not installed:', stats.error); }
  catch (e) { stats.error = String(e && e.message || e); console.error('[Ibrahim Load Control]', e); }
  const observer = new MutationObserver(refresh);
  const start = () => { if (document.documentElement) observer.observe(document.documentElement, { childList: true, subtree: true }); refresh(); };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true }); else start();
  for (const event of ['yt-navigate-finish', 'yt-page-data-updated', 'popstate', 'pageshow', 'hashchange']) window.addEventListener(event, refresh, { passive: true });
  setInterval(refresh, 500);
  console.info('[Ibrahim Load Control] v2.0.0 loaded; buffered hook:', stats.installed);
})();