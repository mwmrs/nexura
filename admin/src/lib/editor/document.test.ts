import { describe, expect, it } from 'vitest';
import { mediaIds } from './document';

const id = (n: number) => `00000000-0000-4000-8000-00000000000${n}`;

describe('mediaIds', () => {
  it('finds shown and linked media', () => {
    expect(
      mediaIds({
        type: 'doc',
        content: [
          { type: 'image', attrs: { mediaId: id(1) } },
          { type: 'audio', attrs: { mediaId: id(8) } },
          { type: 'video', attrs: { mediaId: id(9) } },
          { type: 'gallery', attrs: { mediaIds: [id(1), id(2)] } },
          { type: 'button', attrs: { url: `/media/${id(3)}/original.pdf` } },
          {
            type: 'paragraph',
            content: [
              {
                type: 'text',
                text: 'x',
                marks: [{ type: 'link', attrs: { href: `/media/${id(4)}/original.pdf` } }],
              },
              {
                type: 'text',
                text: 'y',
                marks: [
                  { type: 'link', attrs: { href: `https://x.example/media/${id(5)}/a.pdf` } },
                ],
              },
            ],
          },
        ],
      }),
    ).toEqual([id(1), id(8), id(9), id(2), id(3), id(4)]);
    expect(mediaIds(null)).toEqual([]);
  });
});
