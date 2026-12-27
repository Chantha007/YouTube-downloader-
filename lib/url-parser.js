const YOUTUBE_ID_REGEX = /^[A-Za-z0-9_-]{11}$/;
const YOUTUBE_PATH_ID_REGEX = /^\/(?:shorts|embed|live|v)\/([A-Za-z0-9_-]{11})(?:\/|$)/;
const DIRECT_MEDIA_EXT_REGEX = /\.(mp4|webm|m4v|mov|mkv|mp3|m4a|opus|ogg|wav)(?:$|[?#])/i;

const ALLOWED_YOUTUBE_HOSTS = new Set([
  'youtube.com',
  'www.youtube.com',
  'm.youtube.com',
  'music.youtube.com',
  'youtube-nocookie.com',
  'www.youtube-nocookie.com',
  'youtu.be'
]);

export function extractFirstUrl(rawText) {
  if (typeof rawText !== 'string') return null;
  const match = rawText.trim().match(/https?:\/\/[^\s<>"{}|\\^`[\]]+/i);
  if (!match) return null;
  return match[0].replace(/[.,)\];"']+$/, '');
}

export function isValidHttpUrl(input) {
  if (typeof input !== 'string' || !input.trim()) return false;
  try {
    const url = new URL(input.trim());
    return (url.protocol === 'http:' || url.protocol === 'https:') && Boolean(url.hostname);
  } catch {
    return false;
  }
}

export function isYouTubeUrl(input) {
  if (!isValidHttpUrl(input)) return false;
  try {
    const host = new URL(input.trim()).hostname.toLowerCase();
    return ALLOWED_YOUTUBE_HOSTS.has(host) || host.endsWith('.youtube.com');
  } catch {
    return false;
  }
}

export function extractYouTubeVideoId(input) {
  if (!isYouTubeUrl(input)) return null;
  try {
    const url = new URL(input.trim());
    const host = url.hostname.toLowerCase();

    if (host === 'youtu.be') {
      const segment = url.pathname.replace(/^\/+/, '').split('/')[0];
      return YOUTUBE_ID_REGEX.test(segment) ? segment : null;
    }

    const vParam = url.searchParams.get('v');
    if (vParam && YOUTUBE_ID_REGEX.test(vParam)) {
      return vParam;
    }

    const pathMatch = url.pathname.match(YOUTUBE_PATH_ID_REGEX);
    if (pathMatch && YOUTUBE_ID_REGEX.test(pathMatch[1])) {
      return pathMatch[1];
    }

    return null;
  } catch {
    return null;
  }
}

export function isDirectMediaUrl(input) {
  if (!isValidHttpUrl(input)) return false;
  return DIRECT_MEDIA_EXT_REGEX.test(input.trim());
}

export function isAudioUrl(input) {
  if (!isValidHttpUrl(input)) return false;
  return /\.(mp3|m4a|opus|ogg|wav)(?:$|[?#])/i.test(input.trim());
}

export function normalizeCanonicalYouTubeUrl(input) {
  const extracted = extractFirstUrl(input) ?? String(input ?? '').trim();
  const id = extractYouTubeVideoId(extracted);
  return id ? `https://www.youtube.com/watch?v=${id}` : null;
}
