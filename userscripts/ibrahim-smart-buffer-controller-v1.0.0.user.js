// ==UserScript==
// @name         Ibrahim Smart Buffer Controller
// @namespace    ibrahim.video.buffer
// @version      1.0.0
// @description  Small, bounded forward-buffer controller for MediaSource video players.
// @match        *://*/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(() => {
  'use strict';

  const INSTALL_KEY = '__IBRAHIM_SMART_BUFFER_100__';
  if (window[INSTALL_KEY]) return;
  window[INSTALL_KEY] = true;

  const STORAGE_KEY = 'IBRAHIM_SMART_BUFFER_CONFIG_V1';
  const DEFAULTS = Object.freeze({
    enabled: true,
    target: 3,
    resume: 2,
    seekTarget: 1,
    stability: 0,
    maxQueueMB: 12
  });

  const readConfig = () => {
    try {
      const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || '{}');
      const next = { ...DEFAULTS };
      for (const key of Object.keys(DEFAULTS)) {
        if (typeof saved[key] === 'number' && Number.isFinite(saved[key])) next[key] = saved[key];
      }
      if (typeof saved.enabled === 'boolean') next.enabled = saved.enabled;
      next.target = clamp(next.target, 0.5, 20);
      next.resume = clamp(next.resume, 0.25, next.target);
      next.seekTarget = clamp(next.seekTarget, 0.5, 5);
      next.stability = clamp(next.stability, 0, 180);
      next.maxQueueMB = clamp(next.maxQueueMB, 1, 64);
      return next;
    } catch (_) {
      return { ...DEFAULTS };
    }
  };
  function clamp(n, min, max) { return Math.min(max, Math.max(min, Number(n) || min)); }

  let config = readConfig();
  const saveConfig = () => {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(config)); } catch (_) {}
  };

  const NativeMediaSource = window.MediaSource;
  const NativeManagedMediaSource = window.ManagedMediaSource;
  const SourceBufferCtor = window.SourceBuffer;
  const nativeAppend = SourceBufferCtor && SourceBufferCtor.prototype.appendBuffer;
  const mediaSourceUrls = new WeakMap();
  const sourceBufferMeta = new WeakMap();
  const queues = new WeakMap();
  const videoState = new WeakMap();
  const knownVideos = new Set();
  const knownSourceBuffers = new Set();

  let queuedBytes = 0;
  let appendedBytes = 0;
  let queueLimitBypasses = 0;
  let lastCodec = 'غير معروف';
  let uiHost, panel, toggle, chip, statusLine, bufferLine, queueLine, codecLine, dataLine;

  const byteLength = data => {
    if (data instanceof ArrayBuffer) return data.byteLength;
    if (ArrayBuffer.isView(data)) return data.byteLength;
    return 0;
  };
  const copyBytes = data => {
    if (data instanceof ArrayBuffer) return data.slice(0);
    if (ArrayBuffer.isView(data)) {
      const copy = new Uint8Array(data.buffer, data.byteOffset, data.byteLength).slice();
      if (data instanceof DataView) return new DataView(copy.buffer);
      try { return new data.constructor(copy.buffer); } catch (_) { return copy; }
    }
    return data;
  };
  const queueFor = sb => {
    let queue = queues.get(sb);
    if (!queue) { queue = []; queues.set(sb, queue); }
    return queue;
  };
  const maxQueueBytes = () => config.maxQueueMB * 1024 * 1024;

  function getVideos() {
    document.querySelectorAll('video').forEach(video => knownVideos.add(video));
    for (const video of knownVideos) if (!video.isConnected) knownVideos.delete(video);
    return [...knownVideos];
  }

  function findVideo(mediaSource) {
    const objectUrl = mediaSourceUrls.get(mediaSource);
    return getVideos().find(video =>
      video.srcObject === mediaSource ||
      (objectUrl && (video.currentSrc === objectUrl || video.src === objectUrl))
    ) || null;
  }

  function bufferedAhead(video) {
    if (!video) return 0;
    const time = video.currentTime;
    try {
      for (let i = 0; i < video.buffered.length; i++) {
        const start = video.buffered.start(i);
        const end = video.buffered.end(i);
        if (time >= start - 0.3 && time <= end + 0.3) return Math.max(0, end - time);
      }
    } catch (_) {}
    return 0;
  }

  function stateFor(video) {
    let state = videoState.get(video);
    if (!state) {
      state = { seeking: false, seekAt: 0, held: false };
      videoState.set(video, state);
    }
    return state;
  }

  function targetFor(video) {
    const state = video ? stateFor(video) : null;
    if (state && state.seeking) {
      if (config.stability > 0 && Date.now() - state.seekAt > config.stability * 1000) {
        state.seeking = false;
      } else {
        return Math.min(config.seekTarget, config.target);
      }
    }
    return config.target;
  }

  function isHolding(video) {
    if (!config.enabled || !video) return false;
    const state = stateFor(video);
    const ahead = bufferedAhead(video);
    const target = targetFor(video);
    if (state.seeking && ahead >= config.seekTarget) state.seeking = false;
    const effectiveTarget = state.seeking ? Math.min(config.seekTarget, config.target) : config.target;
    if (!state.held && ahead >= effectiveTarget) state.held = true;
    else if (state.held && ahead <= Math.min(config.resume, effectiveTarget)) state.held = false;
    return state.held;
  }

  function formatBytes(value) {
    if (!value) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB'];
    let amount = value, index = 0;
    while (amount >= 1024 && index < units.length - 1) { amount /= 1024; index++; }
    return amount.toFixed(index ? 1 : 0) + ' ' + units[index];
  }

  function processQueue(sb) {
    const queue = queueFor(sb);
    if (!queue.length || sb.updating) return;
    const meta = sourceBufferMeta.get(sb);
    const video = meta && findVideo(meta.mediaSource);
    if (config.enabled && video && isHolding(video)) return;

    const item = queue.shift();
    queuedBytes = Math.max(0, queuedBytes - item.size);
    try {
      nativeAppend.call(sb, item.data);
      appendedBytes += item.size;
    } catch (error) {
      queue.unshift(item);
      queuedBytes += item.size;
      if (error && error.name !== 'QuotaExceededError' && error.name !== 'InvalidStateError') {
        console.warn('[Ibrahim Buffer] appendBuffer failed:', error);
      }
    }
    refreshUI();
  }

  function registerMediaSource(Constructor) {
    if (!Constructor || !Constructor.prototype) return;
    const proto = Constructor.prototype;
    const nativeAdd = proto.addSourceBuffer;
    if (typeof nativeAdd !== 'function' || nativeAdd.__ibrahim100) return;

    function wrappedAddSourceBuffer(mimeType) {
      const sb = nativeAdd.call(this, mimeType);
      sourceBufferMeta.set(sb, { mediaSource: this, mimeType: String(mimeType || '') });
      knownSourceBuffers.add(sb);
      const codecMatch = String(mimeType || '').match(/codecs\s*=\s*["']?([^"';]+)/i);
      if (codecMatch) lastCodec = codecMatch[1].trim();
      sb.addEventListener('updateend', () => {
        processQueue(sb);
        refreshUI();
      });
      sb.addEventListener('error', refreshUI);
      return sb;
    }
    wrappedAddSourceBuffer.__ibrahim100 = true;
    proto.addSourceBuffer = wrappedAddSourceBuffer;
  }

  if (nativeAppend && SourceBufferCtor) {
    SourceBufferCtor.prototype.appendBuffer = function(data) {
      const meta = sourceBufferMeta.get(this);
      const video = meta && findVideo(meta.mediaSource);
      const queue = queueFor(this);
      const size = byteLength(data);
      const mustQueue = queue.length > 0 || this.updating || (config.enabled && video && isHolding(video));

      if (meta && mustQueue) {
        if (queuedBytes + size <= maxQueueBytes()) {
          queue.push({ data: copyBytes(data), size });
          queuedBytes += size;
          processQueue(this);
          refreshUI();
          return;
        }

        // Fail open rather than lose media or leave the player permanently stalled.
        // This is a bounded-queue safety valve, not a promise of a hard memory ceiling.
        queueLimitBypasses++;
        if (!this.updating && queue.length === 0) {
          const result = nativeAppend.call(this, data);
          appendedBytes += size;
          refreshUI();
          return result;
        }
        // The browser is already updating or earlier media is queued. Keep ordering intact.
        // The incoming item is retained even if the configured soft queue limit is reached.
        queue.push({ data: copyBytes(data), size });
        queuedBytes += size;
        refreshUI();
        return;
      }

      const result = nativeAppend.call(this, data);
      appendedBytes += size;
      refreshUI();
      return result;
    };
  }

  if (window.URL && typeof URL.createObjectURL === 'function') {
    const nativeCreateObjectURL = URL.createObjectURL;
    URL.createObjectURL = function(object) {
      const url = nativeCreateObjectURL.call(this, object);
      try {
        if ((NativeMediaSource && object instanceof NativeMediaSource) ||
            (NativeManagedMediaSource && object instanceof NativeManagedMediaSource)) {
          mediaSourceUrls.set(object, url);
        }
      } catch (_) {}
      return url;
    };
  }

  registerMediaSource(NativeMediaSource);
  registerMediaSource(NativeManagedMediaSource);

  function element(tag, styles, text) {
    const node = document.createElement(tag);
    if (styles) Object.assign(node.style, styles);
    if (text !== undefined) node.textContent = text;
    return node;
  }

  function addSlider(parent, label, key, min, max, step, unit) {
    const wrapper = element('label', { display: 'block', margin: '9px 0', fontSize: '12px', color: '#e5e7eb' });
    const row = element('div', { display: 'flex', justifyContent: 'space-between', gap: '8px', marginBottom: '4px' });
    const value = element('b', { color: '#7dd3fc' }, config[key] + unit);
    const input = element('input', { width: '100%', accentColor: '#38bdf8' });
    input.type = 'range';
    input.min = String(min); input.max = String(max); input.step = String(step); input.value = String(config[key]);
    input.addEventListener('input', () => {
      config[key] = Number(input.value);
      if (key === 'target' && config.resume > config.target) config.resume = config.target;
      value.textContent = config[key] + unit;
      saveConfig();
      refreshUI();
    });
    row.append(element('span', {}, label), value);
    wrapper.append(row, input);
    parent.append(wrapper);
  }

  function buildUI() {
    if (uiHost || !document.documentElement) return;
    uiHost = document.createElement('div');
    const shadow = uiHost.attachShadow ? uiHost.attachShadow({ mode: 'closed' }) : uiHost;
    const root = element('div', {
      position: 'fixed', right: '12px', bottom: '14px', zIndex: '2147483647',
      direction: 'rtl', fontFamily: 'Arial,sans-serif'
    });
    chip = element('button', {
      border: '1px solid #38bdf8', background: '#0b1728', color: '#7dd3fc',
      borderRadius: '9px', padding: '7px 10px', fontWeight: 'bold', cursor: 'pointer'
    }, 'إبراهيم');
    chip.type = 'button';

    panel = element('section', {
      display: 'none', width: 'min(290px,calc(100vw - 28px))', boxSizing: 'border-box',
      padding: '12px', marginBottom: '7px', borderRadius: '12px',
      background: 'rgba(10,16,27,.97)', border: '1px solid #334155',
      color: '#f8fafc', boxShadow: '0 8px 30px #0009'
    });

    const header = element('div', { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '8px' });
    header.append(element('b', {}, 'إعدادات إبراهيم للبفر'));
    const close = element('button', { background: 'transparent', color: 'white', border: '0', fontSize: '18px' }, '×');
    close.type = 'button';
    close.onclick = () => { panel.style.display = 'none'; };
    header.append(close);

    const enabledRow = element('label', { display: 'block', fontSize: '12px', margin: '8px 0' });
    toggle = element('input');
    toggle.type = 'checkbox'; toggle.checked = config.enabled;
    toggle.onchange = () => { config.enabled = toggle.checked; saveConfig(); refreshUI(); };
    enabledRow.append(toggle, document.createTextNode(' تفعيل التحكم'));

    statusLine = element('div', { fontSize: '11px', margin: '6px 0', color: '#93c5fd' });
    bufferLine = element('div', { fontSize: '12px', margin: '6px 0' });
    queueLine = element('div', { fontSize: '11px', margin: '5px 0' });
    codecLine = element('div', { fontSize: '11px', margin: '5px 0' });
    dataLine = element('div', { fontSize: '11px', margin: '5px 0 10px' });

    panel.append(header, enabledRow, statusLine, bufferLine, queueLine, codecLine, dataLine);
    addSlider(panel, 'هدف البفر', 'target', 0.5, 20, 0.5, ' ث');
    addSlider(panel, 'حد الاستئناف', 'resume', 0.25, 19, 0.25, ' ث');
    addSlider(panel, 'هدف البفر بعد التنقل', 'seekTarget', 0.5, 5, 0.5, ' ث');
    addSlider(panel, 'مدة الاستقرار (0 = إيقاف)', 'stability', 0, 180, 5, ' ث');
    panel.append(element('p', {
      fontSize: '10px', color: '#94a3b8', lineHeight: '1.5', marginBottom: '0'
    }, 'يتحكم هذا الإصدار في إدخال المقاطع عبر MediaSource فقط. لا يوقف تنزيل الشبكة نفسه، وقد لا يعمل مع المشغلات الأصلية أو المعزولة داخل Worker.'));

    chip.onclick = () => {
      panel.style.display = panel.style.display === 'none' ? 'block' : 'none';
      refreshUI();
    };
    root.append(panel, chip);
    shadow.append(root);
    document.documentElement.append(uiHost);
  }

  function refreshUI() {
    if (!chip) return;
    const videos = getVideos();
    const video = videos.find(item => !item.paused && !item.ended) || videos[0];
    if (!video) {
      chip.textContent = 'إبراهيم · انتظار الفيديو';
      statusLine.textContent = 'لم يتم العثور على فيديو نشط';
      bufferLine.textContent = 'البفر: —';
      queueLine.textContent = 'المقاطع المؤجلة: ' + formatBytes(queuedBytes);
      codecLine.textContent = 'الترميز: ' + lastCodec;
      dataLine.textContent = 'البيانات المضافة: ' + formatBytes(appendedBytes);
      return;
    }
    const ahead = bufferedAhead(video);
    const holding = isHolding(video);
    chip.textContent = 'إبراهيم · ' + ahead.toFixed(1) + 's';
    statusLine.textContent = 'الحالة: ' + (!config.enabled ? 'متوقف' : holding ? 'إيقاف مؤقت لإدخال المقاطع' : 'إدخال المقاطع مسموح');
    bufferLine.textContent = 'البفر: ' + ahead.toFixed(1) + ' ث / الهدف ' + targetFor(video).toFixed(1) + ' ث';
    queueLine.textContent = 'المقاطع المؤجلة: ' + formatBytes(queuedBytes);
    codecLine.textContent = 'الترميز: ' + lastCodec;
    dataLine.textContent = 'البيانات المضافة: ' + formatBytes(appendedBytes) + ' · تجاوزات حد الطابور: ' + queueLimitBypasses;
  }

  function scanPage() {
    for (const video of getVideos()) {
      if (video.__ibrahimBufferEvents100) continue;
      try { Object.defineProperty(video, '__ibrahimBufferEvents100', { value: true }); } catch (_) {}
      video.addEventListener('timeupdate', () => {
        for (const sb of knownSourceBuffers) processQueue(sb);
        refreshUI();
      }, { passive: true });
      video.addEventListener('seeking', () => {
        const state = stateFor(video);
        state.seeking = true;
        state.seekAt = Date.now();
        state.held = false;
        refreshUI();
      }, { passive: true });
      video.addEventListener('loadedmetadata', refreshUI, { passive: true });
      video.addEventListener('playing', refreshUI, { passive: true });
    }
    buildUI();
    refreshUI();
  }

  const observer = new MutationObserver(scanPage);
  function start() {
    if (!document.documentElement) return;
    observer.observe(document.documentElement, { childList: true, subtree: true });
    scanPage();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start, { once: true });
  } else {
    start();
  }
  window.addEventListener('pageshow', scanPage);
  window.addEventListener('popstate', scanPage);
  window.addEventListener('hashchange', scanPage);
  setInterval(scanPage, 1500);

  console.info('[Ibrahim Buffer] v1.0.0 loaded. MediaSource:', !!nativeAppend);
})();