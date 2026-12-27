import {
  extractYouTubeVideoId,
  normalizeCanonicalYouTubeUrl
} from '../lib/url-parser.js';

/**
 * Fetches official public YouTube metadata via YouTube's oEmbed endpoint.
 * Strictly validates that the target is a canonical YouTube watch URL to prevent SSRF.
 */
export default async function handler(req, res) {
  res.setHeader('Cache-Control', 'no-store');
  if (req.method !== 'GET') {
    res.setHeader('Allow', 'GET');
    return res.status(405).json({ error: 'Method not allowed' });
  }

  const rawUrl = typeof req.query?.url === 'string' ? req.query.url.trim() : '';
  const videoId = extractYouTubeVideoId(rawUrl);
  const canonicalUrl = normalizeCanonicalYouTubeUrl(rawUrl);

  if (!videoId || !canonicalUrl) {
    return res.status(400).json({
      error: 'Please enter a valid YouTube video URL (watch, youtu.be, shorts, embed, or live).'
    });
  }

  const oembedUrl = `https://www.youtube.com/oembed?url=${encodeURIComponent(canonicalUrl)}&format=json`;

  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 8000);
    const upstream = await fetch(oembedUrl, {
      signal: controller.signal,
      headers: {
        'Accept': 'application/json',
        'User-Agent': 'TubeVaultWeb/1.0'
      }
    });
    clearTimeout(timer);

    if (!upstream.ok) {
      const status = upstream.status === 404 || upstream.status === 400 ? 404 : 502;
      return res.status(status).json({
        error: status === 404
          ? 'Video not found, private, or embedding is disabled.'
          : `YouTube metadata service returned HTTP ${upstream.status}.`
      });
    }

    const data = await upstream.json();
    res.setHeader('Cache-Control', 'public, s-maxage=300, stale-while-revalidate=600');
    return res.status(200).json({
      id: videoId,
      canonicalUrl,
      embedUrl: `https://www.youtube-nocookie.com/embed/${videoId}?rel=0`,
      title: data.title || 'Untitled Video',
      authorName: data.author_name || 'YouTube Creator',
      authorUrl: data.author_url || null,
      thumbnailUrl: data.thumbnail_url || `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
      providerName: data.provider_name || 'YouTube'
    });
  } catch (err) {
    const isTimeout = err && err.name === 'AbortError';
    return res.status(504).json({
      error: isTimeout
        ? 'Timed out while reaching YouTube metadata service.'
        : 'Unable to fetch video metadata right now.'
    });
  }
}
