// Early checks for the editor; the server decides (UrlPolicy, Embeds) and answers 422 otherwise.

/** http, https, mailto or a relative URL, like UrlPolicy; no protocol-relative or control characters. */
export function isAllowedUrl(url: string): boolean {
  const value = url.trim();
  if (
    value === '' ||
    value.startsWith('//') ||
    value.startsWith('\\') ||
    /[\u0000-\u001f\u007f]/.test(value)
  ) {
    return false;
  }
  const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(value);
  return scheme === null || ['http', 'https', 'mailto'].includes(scheme[1]!.toLowerCase());
}

const YOUTUBE = [
  'youtube.com',
  'www.youtube.com',
  'm.youtube.com',
  'youtube-nocookie.com',
  'www.youtube-nocookie.com',
];
const VIMEO = ['vimeo.com', 'www.vimeo.com', 'player.vimeo.com'];

/** A YouTube or Vimeo video or a Datawrapper chart URL, like Embeds.parse. */
export function isEmbedUrl(url: string): boolean {
  let parsed: URL;
  try {
    parsed = new URL(url.trim());
  } catch {
    return false;
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    return false;
  }
  const host = parsed.hostname.toLowerCase();
  const path = parsed.pathname;
  if (YOUTUBE.includes(host)) {
    return (
      /^\/(?:embed|shorts|live)\/[A-Za-z0-9_-]{11}\/?$/.test(path) ||
      (path === '/watch' && /(?:^|&)v=[A-Za-z0-9_-]{11}(?:&|$)/.test(parsed.search.slice(1)))
    );
  }
  if (host === 'youtu.be') {
    return /^\/[A-Za-z0-9_-]{11}$/.test(path);
  }
  if (host === 'datawrapper.dwcdn.net') {
    return /^\/[A-Za-z0-9]{5}(?:\/[0-9]{1,4})?\/?$/.test(path);
  }
  if (host === 'datawrapper.de' || host === 'www.datawrapper.de') {
    return /^\/_\/[A-Za-z0-9]{5}\/?$/.test(path);
  }
  return VIMEO.includes(host) && /^\/(?:video\/)?[0-9]{1,12}\/?$/.test(path);
}
