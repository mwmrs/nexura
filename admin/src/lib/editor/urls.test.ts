import { describe, expect, it } from 'vitest';
import { isAllowedUrl, isEmbedUrl } from './urls';

describe('isEmbedUrl', () => {
  it.each([
    'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
    'https://youtu.be/dQw4w9WgXcQ',
    'https://vimeo.com/76979871',
    'https://datawrapper.dwcdn.net/AbC12/3/',
    'https://datawrapper.dwcdn.net/AbC12/',
    'https://www.datawrapper.de/_/AbC12/',
  ])('accepts %s', (url) => {
    expect(isEmbedUrl(url)).toBe(true);
  });

  it.each([
    'https://evil.example/watch?v=dQw4w9WgXcQ',
    'https://datawrapper.dwcdn.net/AbC1/3/',
    'https://datawrapper.dwcdn.net/AbC12/3/x',
    'https://www.datawrapper.de/AbC12/',
    'javascript:alert(1)',
  ])('rejects %s', (url) => {
    expect(isEmbedUrl(url)).toBe(false);
  });
});

describe('isAllowedUrl', () => {
  it('allows relative and http(s) URLs only', () => {
    expect(isAllowedUrl('/2024/05/beitrag')).toBe(true);
    expect(isAllowedUrl('https://example.org')).toBe(true);
    expect(isAllowedUrl('//evil.example')).toBe(false);
    expect(isAllowedUrl('javascript:alert(1)')).toBe(false);
  });
});
