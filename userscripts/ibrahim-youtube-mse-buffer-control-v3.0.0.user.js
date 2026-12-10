// ==UserScript==
// @name         Ibrahim YouTube MSE Buffer Control
// @namespace    https://github.com/Imimkoo/morphe-patches
// @version      3.0.0
// @description  Real MSE append back-pressure for YouTube video SourceBuffers; no fabricated buffered ranges.
// @match        https://www.youtube.com/*
// @match        https://m.youtube.com/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(() => {
  'use strict';

  const KEY = 'ibrahim-youtube-mse-buffer-v3';
  const DEFAULTS = { target: 3, resume: 2, stability: 350, enabled: true };
  const settings = (() => {
    try { return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) || '{}') }; }
    catch (_) { return { ...DEFAULTS }; }
  })();

  const states = new Set();
  const sourceTypes = new WeakMap();
  let activeVideo = null;
  let belowSince = 0;
  let ui = null;
  let stats = { held: 0, released: 0, bypassed: 0, queuedBytes: 0 };

  const clamp = (n, min, max) => Math.max(min, Math.min(max, Number(n) || 0));
  const save = () => {
    settings.target = clamp(settings.target, 0.5, 30);
    settings.resume = clamp(settings.resume, 0.5, 10);
    if (settings.resume >= settings.target) settings.resume = Math.max(0.5, settings.target - 0.5);
    settings.stability = clamp(settings.stability, 0, 5000);
    try { localStorage.setItem(KEY, JSON.stringify(settings)); } catch (_) {}
    belowSince = 0;
    updateUI();
  };

  function getVideo() {
    const videos = [...document.querySelectorAll('video')];
    return videos.find(v => !v.paused && v.readyState >= 2) ||
      videos.find(v => v.readyState >= 2) || videos[0] || null;
  }

  function getAhead(video) {
    if (!video || !video.buffered || !video.buffered.length) return 0;
    const t = video.currentTime;
    for (let i = 0; i < video.buffered.length; i++) {
      const start = video.buffered.start(i), end = video.buffered.end(i);
      if (t >= start - 0.35 && t <= end + 0.15) return Math.max(0, end - t);
    }
    return 0;
  }

  function copyChunk(data) {
    if (data instanceof ArrayBuffer) return data.slice(0);
    if (ArrayBuffer.isView(data)) return data.slice ? data.slice() : new data.constructor(data);
    return data;
  }

  function chunkSize(data) {
    return data instanceof ArrayBuffer ? data.byteLength :
      (ArrayBuffer.isView(data) ? data.byteLength : 0);
  }

  function canRelease(video) {
    const ahead = getAhead(video);
    if (ahead >= settings.target) { belowSince = 0; return false; }
    // Start a release cycle only after the resume threshold has remained stable.
    // Once started, drain queued chunks only until the target threshold is reached.
    if (!belowSince) {
      if (ahead > settings.resume) return false;
      belowSince = performance.now();
      return settings.stability === 0;
    }
    return performance.now() - belowSince >= settings.stability;
  }

  function updateQueueBytes() {
    let total = 0;
    for (const s of states) total += s.bytes;
    stats.queuedBytes = total;
  }

  function flushState(s) {
    if (!settings.enabled || !s.queue.length || s.sourceBuffer.updating || s.sourceBuffer.removed) return;
    const video = getVideo();
    if (!video) return;
    if (!canRelease(video)) return;
    const item = s.queue.shift();
    s.bytes -= item.size;
    updateQueueBytes();
    try {
      s.original.call(s.sourceBuffer, item.data);
      stats.released++;
    } catch (e) {
      // Restore the item if MSE is temporarily unable to accept it.
      s.queue.unshift(item);
      s.bytes += item.size;
      updateQueueBytes();
      if (!(e && e.name === 'InvalidStateError')) console.warn('[Ibrahim Buffer] append release failed:', e);
    }
    updateUI();
  }

  function flushAll() {
    activeVideo = getVideo();
    for (const s of states) flushState(s);
    updateUI();
  }

  const NativeAdd = MediaSource.prototype.addSourceBuffer;
  MediaSource.prototype.addSourceBuffer = function(mimeType) {
    const sb = NativeAdd.call(this, mimeType);
    const isVideo = /video\//i.test(String(mimeType)) ||
      /(?:av01|avc1|vp09|vp9|hev1|hvc1)/i.test(String(mimeType));
    if (!isVideo) return sb;

    const state = { sourceBuffer: sb, original: sb.appendBuffer, queue: [], bytes: 0, mimeType: String(mimeType) };
    states.add(state);
    sourceTypes.set(sb, state);

    const nativeAppend = state.original;
    sb.appendBuffer = function(data) {
      if (!settings.enabled) return nativeAppend.call(this, data);
      const video = getVideo();
      if (!video) return nativeAppend.call(this, data);
      const ahead = getAhead(video);
      if (ahead < settings.target && state.queue.length === 0) {
        return nativeAppend.call(this, data);
      }

      const size = chunkSize(data);
      // Bound the userscript's own pending memory. On overflow, pass through rather
      // than deadlocking playback or growing an unbounded JavaScript queue.
      if (state.bytes + size > 32 * 1024 * 1024 || state.queue.length >= 48) {
        stats.bypassed++;
        console.warn('[Ibrahim Buffer] queue cap reached; passing this append through.');
        return nativeAppend.call(this, data);
      }
      const held = copyChunk(data);
      state.queue.push({ data: held, size });
      state.bytes += size;
      stats.held++;
      updateQueueBytes();
      updateUI();
    };

    sb.addEventListener('updateend', () => flushState(state));
    sb.addEventListener('error', () => { state.queue.length = 0; state.bytes = 0; updateQueueBytes(); updateUI(); });
    return sb;
  };

  // Keep the gate responsive while the player is running. No polling loop is used.
  document.addEventListener('timeupdate', flushAll, true);
  document.addEventListener('seeking', () => { belowSince = 0; }, true);
  document.addEventListener('loadedmetadata', flushAll, true);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) flushAll(); });

  function makeUI() {
    if (ui || !document.documentElement) return;
    const host = document.createElement('div');
    host.id = 'ibrahim-mse-buffer';
    host.style.cssText = 'position:fixed;z-index:2147483647;right:10px;bottom:12px;font:12px/1.4 system-ui;color:#eee;';
    host.innerHTML = `
      <button id="ib-toggle" style="background:#202124;color:#fff;border:1px solid #666;border-radius:18px;padding:7px 13px">Ibrahim · Buffer</button>
      <section id="ib-panel" style="display:none;margin-top:6px;padding:11px;background:#171717;border:1px solid #555;border-radius:10px;width:230px;box-shadow:0 4px 20px #0008">
        <div style="display:flex;justify-content:space-between;align-items:center"><b>Video buffer control</b><label><input id="ib-enabled" type="checkbox"> ON</label></div>
        <label style="display:block;margin-top:9px">Target buffer: <b id="ib-target-val"></b>s
          <input id="ib-target" type="range" min="0.5" max="30" step="0.5" style="width:100%">
        </label>
        <label style="display:block;margin-top:6px">Resume buffer: <b id="ib-resume-val"></b>s
          <input id="ib-resume" type="range" min="0.5" max="10" step="0.5" style="width:100%">
        </label>
        <label style="display:block;margin-top:6px">Stability: <b id="ib-stability-val"></b>ms
          <input id="ib-stability" type="range" min="0" max="2000" step="50" style="width:100%">
        </label>
        <div id="ib-stats" style="margin-top:9px;color:#bbb;white-space:pre-line"></div>
        <div style="margin-top:8px;color:#999;font-size:10px">MSE append control · no fake buffered values</div>
      </section>`;
    document.documentElement.appendChild(host);
    ui = host;
    const $ = id => host.querySelector('#' + id);
    $('ib-toggle').addEventListener('click', () => {
      const panel = $('ib-panel');
      panel.style.display = panel.style.display === 'none' ? 'block' : 'none';
      updateUI();
    });
    $('ib-enabled').addEventListener('change', e => { settings.enabled = e.target.checked; save(); if (settings.enabled) flushAll(); });
    $('ib-target').addEventListener('input', e => { settings.target = Number(e.target.value); if (settings.resume >= settings.target) settings.resume = Math.max(.5, settings.target - .5); save(); });
    $('ib-resume').addEventListener('input', e => { settings.resume = Number(e.target.value); if (settings.resume >= settings.target) settings.target = Math.min(30, settings.resume + .5); save(); });
    $('ib-stability').addEventListener('input', e => { settings.stability = Number(e.target.value); save(); });
    updateUI();
  }

  function updateUI() {
    if (!ui) return;
    const $ = id => ui.querySelector('#' + id);
    const ahead = getAhead(getVideo());
    $('ib-enabled').checked = !!settings.enabled;
    $('ib-target').value = settings.target;
    $('ib-resume').value = settings.resume;
    $('ib-stability').value = settings.stability;
    $('ib-target-val').textContent = settings.target.toFixed(1);
    $('ib-resume-val').textContent = settings.resume.toFixed(1);
    $('ib-stability-val').textContent = settings.stability;
    $('ib-stats').textContent =
      'Current video buffer: ' + ahead.toFixed(1) + 's\n' +
      'Held appends: ' + stats.held + ' · released: ' + stats.released +
      '\nQueued memory: ' + (stats.queuedBytes / 1048576).toFixed(1) + ' MB' +
      '\nQueue-cap bypasses: ' + stats.bypassed;
  }

  const observer = new MutationObserver(() => {
    if (!ui && document.documentElement) makeUI();
  });
  observer.observe(document, { childList: true, subtree: true });
  if (document.documentElement) makeUI();
  window.addEventListener('pageshow', flushAll);
  console.info('[Ibrahim Buffer] v3 loaded; MSE append gate installed.');
})();
