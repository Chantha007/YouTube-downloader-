export default function handler(req, res) {
  res.setHeader('Cache-Control', 'no-store');
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    res.setHeader('Allow', 'GET, HEAD');
    return res.status(405).json({ error: 'Method not allowed' });
  }

  return res.status(200).json({
    ok: true,
    app: 'TubeVault Web',
    version: '1.0.0',
    runtime: 'vercel-serverless',
    capabilities: {
      youtubeMetadataPreview: true,
      youtubeEmbedPlayer: true,
      localMediaPlayer: true,
      directMediaUrlPlayer: true,
      serverSideYtDlpDownload: false
    },
    androidAppRepo: 'https://github.com/Chantha007/YouTube-downloader-'
  });
}
