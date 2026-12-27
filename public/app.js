const YOUTUBE_ID_REGEX = /^[A-Za-z0-9_-]{11}$/;
const YOUTUBE_PATH_ID_REGEX = /^\/(?:shorts|embed|live|v)\/([A-Za-z0-9_-]{11})(?:\/|$)/;
const DIRECT_MEDIA_REGEX = /\.(mp4|webm|m4v|mov|mkv|mp3|m4a|opus|ogg|wav)(?:$|[?#])/i;
const AUDIO_REGEX = /\.(mp3|m4a|opus|ogg|wav)(?:$|[?#])/i;
const ALLOWED_YT_HOSTS = new Set([
  'youtube.com', 'www.youtube.com', 'm.youtube.com',
  'music.youtube.com', 'youtube-nocookie.com', 'www.youtube-nocookie.com', 'youtu.be'
]);

const HISTORY_KEY = 'tubevault_web_history_v1';
const $ = (id) => document.getElementById(id);

const state = {
  history: loadHistory(),
  localFiles: [],
  activeLocalIndex: -1,
  activeObjectUrl: null,
  speed: 1,
  loop: false
};

function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, (ch) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[ch]));
}

function showToast(message) {
  const el = $('toast');
  el.textContent = message;
  el.classList.remove('hidden');
  clearTimeout(window.__tvToast);
  window.__tvToast = setTimeout(() => el.classList.add('hidden'), 2600);
}

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  let idx = 0;
  let val = bytes;
  while (val >= 1024 && idx < units.length - 1) {
    val /= 1024;
    idx += 1;
  }
  return `${val.toFixed(idx >= 2 ? 1 : 0)} ${units[idx]}`;
}

function extractFirstUrl(raw) {
  const m = String(raw ?? '').trim().match(/https?:\/\/[^\s<>"{}|\\^`[\]]+/i);
  return m ? m[0].replace(/[.,)\];"']+$/, '') : null;
}

function parseYouTubeId(raw) {
  try {
    const u = new URL(raw);
    const host = u.hostname.toLowerCase();
    if (!ALLOWED_YT_HOSTS.has(host) && !host.endsWith('.youtube.com')) return null;
    if (host === 'youtu.be') {
      const id = u.pathname.replace(/^\/+/, '').split('/')[0];
      return YOUTUBE_ID_REGEX.test(id) ? id : null;
    }
    const v = u.searchParams.get('v');
    if (v && YOUTUBE_ID_REGEX.test(v)) return v;
    const match = u.pathname.match(YOUTUBE_PATH_ID_REGEX);
    return match && YOUTUBE_ID_REGEX.test(match[1]) ? match[1] : null;
  } catch {
    return null;
  }
}

function isValidHttpUrl(raw) {
  try {
    const u = new URL(raw);
    return u.protocol === 'http:' || u.protocol === 'https:';
  } catch {
    return false;
  }
}

function loadHistory() {
  try {
    const parsed = JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]');
    return Array.isArray(parsed) ? parsed.slice(0, 15) : [];
  } catch {
    return [];
  }
}

function saveHistory(entry) {
  const next = [entry, ...state.history.filter((h) => h.url !== entry.url)].slice(0, 15);
  state.history = next;
  try {
    localStorage.setItem(HISTORY_KEY, JSON.stringify(next));
  } catch {
    // Ignore quota errors
  }
  renderHistory();
}

function renderHistory() {
  const card = $('historyCard');
  const list = $('historyList');
  if (!state.history.length) {
    card.classList.add('hidden');
    return;
  }
  card.classList.remove('hidden');
  list.innerHTML = state.history.map((item, idx) => `
    <div class="list-item" data-history-idx="${idx}">
      <div class="row" style="min-width:0; flex:1;">
        ${item.thumbnailUrl ? `<img class="meta-thumb" src="${esc(item.thumbnailUrl)}" alt="" />` : ''}
        <div style="min-width:0;">
          <div class="meta-title" style="font-size:14px;">${esc(item.title)}</div>
          <div class="subtitle">${esc(item.subtitle || item.url)}</div>
        </div>
      </div>
      <span class="subtitle" style="font-size:12px;">Play</span>
    </div>
  `).join('');

  list.querySelectorAll('[data-history-idx]').forEach((node) => {
    node.addEventListener('click', () => {
      const entry = state.history[Number(node.dataset.historyIdx)];
      if (entry) {
        $('urlInput').value = entry.url;
        loadStreamUrl(entry.url);
      }
    });
  });
}

// Tabs
document.querySelectorAll('.tab-btn').forEach((btn) => {
  btn.addEventListener('click', () => {
    const tab = btn.dataset.tab;
    document.querySelectorAll('.tab-btn').forEach((b) => b.classList.toggle('active', b === btn));
    ['stream', 'local', 'android'].forEach((t) => $('tab-' + t).classList.toggle('hidden', t !== tab));
  });
});

// Stream & Preview
async function loadStreamUrl(rawInput) {
  const extracted = extractFirstUrl(rawInput) || String(rawInput ?? '').trim();
  const errorEl = $('urlError');
  errorEl.classList.add('hidden');

  if (!isValidHttpUrl(extracted)) {
    errorEl.textContent = 'Please enter a valid http:// or https:// URL.';
    errorEl.classList.remove('hidden');
    return;
  }

  $('loadBtn').disabled = true;
  $('loadBtn').textContent = 'Loading…';

  try {
    const ytId = parseYouTubeId(extracted);
    if (ytId) {
      let meta = {
        id: ytId,
        canonicalUrl: `https://www.youtube.com/watch?v=${ytId}`,
        embedUrl: `https://www.youtube-nocookie.com/embed/${ytId}?rel=0`,
        title: `YouTube Video (${ytId})`,
        authorName: 'YouTube',
        thumbnailUrl: `https://i.ytimg.com/vi/${ytId}/hqdefault.jpg`
      };

      const res = await fetch(`/api/oembed?url=${encodeURIComponent(meta.canonicalUrl)}`);
      if (res.ok) {
        const data = await res.json();
        meta = { ...meta, ...data };
      } else if (res.status === 404) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Video unavailable or embedding is disabled.');
      }

      $('streamStage').innerHTML = `
        <div class="player-frame">
          <iframe
            src="${esc(meta.embedUrl)}"
            title="${esc(meta.title)}"
            allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
            allowfullscreen
          ></iframe>
        </div>
      `;
      $('streamThumb').src = meta.thumbnailUrl || '';
      $('streamThumb').classList.toggle('hidden', !meta.thumbnailUrl);
      $('streamTitle').textContent = meta.title;
      $('streamAuthor').textContent = `${meta.authorName} · Privacy-enhanced YouTube player`;
      $('streamDownloadBtn').classList.add('hidden');
      $('streamExternalBtn').href = meta.canonicalUrl;
      $('streamExternalBtn').textContent = 'Open on YouTube';
      $('streamExternalBtn').classList.remove('hidden');
      $('streamPreviewCard').classList.remove('hidden');

      saveHistory({
        url: meta.canonicalUrl,
        title: meta.title,
        subtitle: meta.authorName,
        thumbnailUrl: meta.thumbnailUrl
      });
      return;
    }

    if (DIRECT_MEDIA_REGEX.test(extracted)) {
      const fileName = decodeURIComponent(extracted.split('?')[0].split('/').pop() || 'Media File');
      const isAudio = AUDIO_REGEX.test(extracted);
      $('streamStage').innerHTML = isAudio
        ? `<div class="audio-stage"><div class="meta-title">${esc(fileName)}</div><audio controls autoplay src="${esc(extracted)}"></audio></div>`
        : `<div class="player-frame"><video controls autoplay playsinline src="${esc(extracted)}"></video></div>`;

      $('streamThumb').classList.add('hidden');
      $('streamTitle').textContent = fileName;
      $('streamAuthor').textContent = isAudio ? 'Direct audio stream' : 'Direct video stream';
      $('streamDownloadBtn').href = extracted;
      $('streamDownloadBtn').classList.remove('hidden');
      $('streamExternalBtn').href = extracted;
      $('streamExternalBtn').textContent = 'Open Link';
      $('streamExternalBtn').classList.remove('hidden');
      $('streamPreviewCard').classList.remove('hidden');

      saveHistory({ url: extracted, title: fileName, subtitle: 'Direct Media URL', thumbnailUrl: '' });
      return;
    }

    throw new Error('Supported links: YouTube URLs (watch, youtu.be, shorts, live, embed) or direct .mp4/.webm/.mp3/.m4a URLs.');
  } catch (err) {
    errorEl.textContent = err.message || 'Unable to load URL.';
    errorEl.classList.remove('hidden');
  } finally {
    $('loadBtn').disabled = false;
    $('loadBtn').textContent = 'Load Video';
  }
}

$('urlForm').addEventListener('submit', (e) => {
  e.preventDefault();
  loadStreamUrl($('urlInput').value);
});

$('pasteBtn').addEventListener('click', async () => {
  try {
    const text = await navigator.clipboard.readText();
    const url = extractFirstUrl(text);
    if (!url) {
      showToast('No URL found in clipboard');
      return;
    }
    $('urlInput').value = url;
    loadStreamUrl(url);
  } catch {
    showToast('Clipboard access blocked — paste directly in the input box');
  }
});

$('clearHistoryBtn').addEventListener('click', () => {
  state.history = [];
  localStorage.removeItem(HISTORY_KEY);
  renderHistory();
});

// Local Media Player
const dropzone = $('dropzone');
const localInput = $('localFileInput');

dropzone.addEventListener('click', () => localInput.click());
dropzone.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' || e.key === ' ') {
    e.preventDefault();
    localInput.click();
  }
});
dropzone.addEventListener('dragover', (e) => {
  e.preventDefault();
  dropzone.classList.add('dragover');
});
dropzone.addEventListener('dragleave', () => dropzone.classList.remove('dragover'));
dropzone.addEventListener('drop', (e) => {
  e.preventDefault();
  dropzone.classList.remove('dragover');
  addLocalFiles(e.dataTransfer.files);
});
localInput.addEventListener('change', () => addLocalFiles(localInput.files));

function addLocalFiles(fileList) {
  const files = Array.from(fileList || []).filter((f) =>
    f.type.startsWith('video/') || f.type.startsWith('audio/') || /\.(mp4|webm|mkv|mov|mp3|m4a|ogg|wav|opus)$/i.test(f.name)
  );
  if (!files.length) {
    showToast('Please select video or audio files');
    return;
  }
  const startIdx = state.localFiles.length;
  state.localFiles.push(...files);
  renderLocalQueue();
  if (state.activeLocalIndex === -1) {
    playLocalIndex(startIdx);
  } else {
    showToast(`Added ${files.length} file(s) to playlist`);
  }
}

function getActiveLocalMediaEl() {
  return $('localStage').querySelector('video, audio');
}

function playLocalIndex(idx) {
  const file = state.localFiles[idx];
  if (!file) return;
  if (state.activeObjectUrl) URL.revokeObjectURL(state.activeObjectUrl);
  state.activeLocalIndex = idx;
  const objectUrl = URL.createObjectURL(file);
  state.activeObjectUrl = objectUrl;

  const isAudio = file.type.startsWith('audio/') || /\.(mp3|m4a|ogg|wav|opus)$/i.test(file.name);
  $('localStage').innerHTML = isAudio
    ? `<div class="audio-stage"><div class="meta-title">${esc(file.name)}</div><audio controls autoplay src="${objectUrl}"></audio></div>`
    : `<div class="player-frame"><video controls autoplay playsinline src="${objectUrl}"></video></div>`;

  const media = getActiveLocalMediaEl();
  if (media) {
    media.playbackRate = state.speed;
    media.loop = state.loop;
    media.addEventListener('ended', () => {
      if (!state.loop && state.activeLocalIndex + 1 < state.localFiles.length) {
        playLocalIndex(state.activeLocalIndex + 1);
      }
    });
  }

  $('localTitle').textContent = file.name;
  $('localMeta').textContent = `${isAudio ? 'Audio' : 'Video'} · ${formatBytes(file.size)}`;
  $('localPipBtn').classList.toggle('hidden', isAudio || !document.pictureInPictureEnabled);
  $('localPlayerCard').classList.remove('hidden');
  renderLocalQueue();
}

function renderLocalQueue() {
  const card = $('localQueueCard');
  const list = $('localQueueList');
  if (!state.localFiles.length) {
    card.classList.add('hidden');
    return;
  }
  card.classList.remove('hidden');
  list.innerHTML = state.localFiles.map((file, idx) => `
    <div class="list-item ${idx === state.activeLocalIndex ? 'active' : ''}" data-local-idx="${idx}">
      <div style="min-width:0;">
        <div class="meta-title" style="font-size:14px;">${esc(file.name)}</div>
        <div class="subtitle">${formatBytes(file.size)}</div>
      </div>
      <span class="subtitle" style="font-size:12px;">${idx === state.activeLocalIndex ? 'Playing' : 'Play'}</span>
    </div>
  `).join('');

  list.querySelectorAll('[data-local-idx]').forEach((el) => {
    el.addEventListener('click', () => playLocalIndex(Number(el.dataset.localIdx)));
  });
}

document.querySelectorAll('[data-speed]').forEach((chip) => {
  chip.addEventListener('click', () => {
    state.speed = Number(chip.dataset.speed);
    document.querySelectorAll('[data-speed]').forEach((c) => c.classList.toggle('active', c === chip));
    const media = getActiveLocalMediaEl();
    if (media) media.playbackRate = state.speed;
  });
});

$('localLoopBtn').addEventListener('click', () => {
  state.loop = !state.loop;
  $('localLoopBtn').classList.toggle('active', state.loop);
  const media = getActiveLocalMediaEl();
  if (media) media.loop = state.loop;
});

$('localPipBtn').addEventListener('click', async () => {
  const video = $('localStage').querySelector('video');
  if (!video || !document.pictureInPictureEnabled) return;
  try {
    if (document.pictureInPictureElement) await document.exitPictureInPicture();
    else await video.requestPictureInPicture();
  } catch {
    showToast('Picture-in-Picture unavailable');
  }
});

$('clearLocalBtn').addEventListener('click', () => {
  if (state.activeObjectUrl) URL.revokeObjectURL(state.activeObjectUrl);
  state.activeObjectUrl = null;
  state.localFiles = [];
  state.activeLocalIndex = -1;
  $('localStage').innerHTML = '';
  $('localPlayerCard').classList.add('hidden');
  renderLocalQueue();
});

// Keyboard shortcuts for local player
window.addEventListener('keydown', (e) => {
  if (['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName)) return;
  if ($('tab-local').classList.contains('hidden')) return;
  const media = getActiveLocalMediaEl();
  if (!media) return;

  if (e.code === 'Space') {
    e.preventDefault();
    if (media.paused) media.play(); else media.pause();
  } else if (e.key === 'ArrowLeft') {
    media.currentTime = Math.max(0, media.currentTime - 10);
  } else if (e.key === 'ArrowRight') {
    media.currentTime = Math.min(media.duration || Infinity, media.currentTime + 10);
  } else if (e.key.toLowerCase() === 'm') {
    media.muted = !media.muted;
  } else if (e.key.toLowerCase() === 'f' && media.tagName === 'VIDEO') {
    if (document.fullscreenElement) document.exitFullscreen();
    else media.requestFullscreen?.();
  }
});

// LAN dashboard launcher
$('openLanBtn').addEventListener('click', () => {
  const url = $('lanUrlInput').value.trim();
  if (!isValidHttpUrl(url)) {
    showToast('Enter the URL shown in TubeVault (e.g. http://192.168.1.42:8080)');
    return;
  }
  window.open(url, '_blank', 'noopener');
});

// API health check
fetch('/api/health')
  .then((r) => (r.ok ? r.json() : null))
  .then((info) => {
    if (info?.ok) {
      $('statusText').textContent = 'Ready · Vercel';
    }
  })
  .catch(() => {
    $('statusText').textContent = 'Offline mode';
  });

renderHistory();
