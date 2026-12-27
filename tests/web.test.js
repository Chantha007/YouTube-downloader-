import test from 'node:test';
import assert from 'node:assert/strict';
import {
  extractFirstUrl,
  extractYouTubeVideoId,
  isAudioUrl,
  isDirectMediaUrl,
  isValidHttpUrl,
  isYouTubeUrl,
  normalizeCanonicalYouTubeUrl
} from '../lib/url-parser.js';
import healthHandler from '../api/health.js';
import oembedHandler from '../api/oembed.js';

function createMockRes() {
  const res = {
    statusCode: 200,
    headers: {},
    body: null,
    setHeader(k, v) {
      this.headers[k] = v;
    },
    status(code) {
      this.statusCode = code;
      return this;
    },
    json(payload) {
      this.body = payload;
      return this;
    }
  };
  return res;
}

test('extractFirstUrl extracts clean URL from shared text', () => {
  assert.equal(
    extractFirstUrl('Watch this: https://youtu.be/dQw4w9WgXcQ?si=abc123.'),
    'https://youtu.be/dQw4w9WgXcQ?si=abc123'
  );
  assert.equal(extractFirstUrl('no links here'), null);
});

test('extractYouTubeVideoId supports all common formats', () => {
  assert.equal(extractYouTubeVideoId('https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s'), 'dQw4w9WgXcQ');
  assert.equal(extractYouTubeVideoId('https://youtu.be/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
  assert.equal(extractYouTubeVideoId('https://m.youtube.com/shorts/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
  assert.equal(extractYouTubeVideoId('https://music.youtube.com/watch?v=dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
  assert.equal(extractYouTubeVideoId('https://www.youtube.com/embed/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
  assert.equal(extractYouTubeVideoId('https://www.youtube.com/live/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
});

test('SSRF guards reject non-YouTube and non-HTTP URLs', () => {
  assert.equal(isValidHttpUrl('http://127.0.0.1:8080/'), true);
  assert.equal(isValidHttpUrl('file:///etc/passwd'), false);
  assert.equal(isYouTubeUrl('https://evil-youtube.com/watch?v=dQw4w9WgXcQ'), false);
  assert.equal(isYouTubeUrl('https://169.254.169.254/latest/meta-data/'), false);
  assert.equal(normalizeCanonicalYouTubeUrl('https://vimeo.com/123456'), null);
  assert.equal(
    normalizeCanonicalYouTubeUrl('https://youtu.be/dQw4w9WgXcQ?t=5'),
    'https://www.youtube.com/watch?v=dQw4w9WgXcQ'
  );
});

test('direct media URL detection', () => {
  assert.equal(isDirectMediaUrl('https://example.com/video.mp4?token=123'), true);
  assert.equal(isDirectMediaUrl('https://example.com/audio.mp3'), true);
  assert.equal(isAudioUrl('https://example.com/audio.m4a'), true);
  assert.equal(isAudioUrl('https://example.com/video.mp4'), false);
  assert.equal(isDirectMediaUrl('https://example.com/page.html'), false);
});

test('api/health returns capabilities JSON and rejects POST', () => {
  const getRes = createMockRes();
  healthHandler({ method: 'GET' }, getRes);
  assert.equal(getRes.statusCode, 200);
  assert.equal(getRes.headers['Cache-Control'], 'no-store');
  assert.equal(getRes.body.ok, true);
  assert.equal(getRes.body.capabilities.youtubeEmbedPlayer, true);
  assert.equal(getRes.body.capabilities.serverSideYtDlpDownload, false);

  const postRes = createMockRes();
  healthHandler({ method: 'POST' }, postRes);
  assert.equal(postRes.statusCode, 405);
  assert.equal(postRes.headers.Allow, 'GET, HEAD');
});

test('api/oembed rejects non-YouTube URLs and unsupported methods', async () => {
  const badMethod = createMockRes();
  await oembedHandler({ method: 'POST', query: {} }, badMethod);
  assert.equal(badMethod.statusCode, 405);
  assert.equal(badMethod.headers['Cache-Control'], 'no-store');

  const badUrl = createMockRes();
  await oembedHandler({ method: 'GET', query: { url: 'http://169.254.169.254/latest/meta-data' } }, badUrl);
  assert.equal(badUrl.statusCode, 400);
  assert.equal(badUrl.headers['Cache-Control'], 'no-store');

  const missingUrl = createMockRes();
  await oembedHandler({ method: 'GET', query: {} }, missingUrl);
  assert.equal(missingUrl.statusCode, 400);
});
