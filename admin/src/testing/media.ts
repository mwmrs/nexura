import { File as NodeFile } from 'node:buffer';
import type { Media } from '../lib/media/media';

export const ID = '0b6f5c2e-1a3d-4c8e-9f00-000000000001';

/** A medium as the API sends it. */
export function medium(overrides: Partial<Media> = {}): Media {
  const id = overrides.id ?? ID;
  return {
    id,
    filename: 'strand.jpg',
    mimeType: 'image/jpeg',
    sizeBytes: 204_800,
    url: `/media/${id}/original.jpg`,
    thumbnailUrl: `/media/${id}/w320.webp`,
    width: 1600,
    height: 1200,
    alt: 'Ein Strand',
    aiAllowed: false,
    altAi: false,
    visibility: 'public',
    uploadedBy: 1,
    uploaderName: 'Anna',
    createdAt: '2026-11-01T10:00:00Z',
    updatedAt: '2026-11-01T10:00:00Z',
    version: 2,
    permissions: { write: true, delete: true, aiAllowed: true },
    ...overrides,
  };
}

/** A file the test environment's FormData accepts (jsdom's own File is not). */
export function file(name: string): File {
  return new NodeFile(['x'], name, { type: 'image/png' }) as unknown as File;
}

/** A file of the given size, of which only the parts that are sent take up memory. */
export function largeFile(name: string, type: string, size: number): File {
  const source = new NodeFile(['x'], name, { type });
  Object.defineProperty(source, 'size', { value: size });
  Object.defineProperty(source, 'slice', {
    value: (start: number, end: number) => new Blob([`${start}-${Math.min(end, size)}`]),
  });
  return source as unknown as File;
}
