import { api } from '../api/client';
import { problemMessage, ruleMessage, send, type Problem } from '../api/problem';
import type { components } from '../api/schema';

export type Media = components['schemas']['MediaDetail'];
export type MediaVisibility = components['schemas']['MediaVisibility'];

/** What the upload of one file led to: a new medium, one already in the library, or an error. */
export type UploadOutcome =
  | { file: File; status: 'created' | 'existing'; media: Media }
  | { file: File; status: 'failed'; message: string };

/** File types the server accepts (SPEC §11); it decides by the signature, this only filters the dialog. */
const IMAGE_TYPES = 'image/jpeg,image/png,image/gif,image/webp';
const AUDIO_TYPES = 'audio/mpeg,audio/mp4,audio/x-m4a';
const VIDEO_TYPES = 'video/mp4,video/webm';
export const ALL_TYPES = `${IMAGE_TYPES},application/pdf,${AUDIO_TYPES},${VIDEO_TYPES}`;

export type MediaKind = 'image' | 'audio' | 'video' | 'pdf';

export function kindOf(media: Media): MediaKind {
  const type = media.mimeType.split('/')[0];
  return type === 'image' || type === 'audio' || type === 'video' ? type : 'pdf';
}

/** What the file dialog offers for a kind. */
export function typesOf(kind: MediaKind | undefined): string {
  switch (kind) {
    case 'image':
      return IMAGE_TYPES;
    case 'audio':
      return AUDIO_TYPES;
    case 'video':
      return VIDEO_TYPES;
    default:
      return ALL_TYPES;
  }
}

/** Stands in for the preview of media without a thumbnail. */
export const KIND_BADGES: Record<MediaKind, string> = {
  image: '',
  audio: 'Audio',
  video: 'Video',
  pdf: 'PDF',
};

/** Who may upload (SPEC §6.1); the server checks again. */
export function mayUpload(role: string | undefined): boolean {
  return role === 'admin' || role === 'editor' || role === 'author';
}

/** The message for a failed upload: the rule for `file` if there is one. */
export function uploadMessage(problem: Problem): string {
  const file = problem.errors.find((error) => error.field === 'file');
  return file ? ruleMessage(file.message) : problemMessage(problem);
}

/**
 * Uploads the files one after another (SPEC §11): every waiting request would hold its file
 * in the server's temporary directory. After the upload limit (429) the rest is not sent.
 */
export async function uploadFiles(
  files: File[],
  visibility: MediaVisibility,
  onEach: (outcome: UploadOutcome, index: number) => void = () => {},
): Promise<UploadOutcome[]> {
  const outcomes: UploadOutcome[] = [];
  let limited: string | null = null;
  for (const [index, file] of files.entries()) {
    let outcome: UploadOutcome;
    if (limited !== null) {
      outcome = { file, status: 'failed', message: limited };
    } else {
      const form = new FormData();
      form.append('file', file);
      form.append('visibility', visibility);
      try {
        const result = await send(
          api.POST('/api/v1/media', { body: { visibility }, bodySerializer: () => form }),
        );
        if (result.ok) {
          remember([result.data]);
          outcome = {
            file,
            status: result.response.status === 201 ? 'created' : 'existing',
            media: result.data,
          };
        } else {
          outcome = { file, status: 'failed', message: uploadMessage(result.problem) };
          if (result.problem.status === 429) {
            limited = outcome.message;
          }
        }
      } catch {
        outcome = {
          file,
          status: 'failed',
          message: problemMessage({ status: 0, type: 'about:blank', errors: [] }),
        };
      }
    }
    outcomes.push(outcome);
    onEach(outcome, index);
  }
  return outcomes;
}

// Media by ID for the editor's previews and the featured image; filled by lists and uploads.
const known = new Map<string, Promise<Media | null>>();

export function remember(items: Media[]): void {
  for (const item of items) {
    known.set(item.id, Promise.resolve(item));
  }
}

/** The medium, or null if it is unknown, deleted or not visible to the user. */
export function lookup(id: string): Promise<Media | null> {
  let entry = known.get(id);
  if (entry === undefined) {
    entry = api
      .GET('/api/v1/media/{id}', { params: { path: { id } } })
      .then(({ data, response }) => (response.ok ? (data ?? null) : null))
      .catch(() => {
        // Ask again next time: the network may be back.
        known.delete(id);
        return null;
      });
    known.set(id, entry);
  }
  return entry;
}

/** Empties the cache, e.g. between tests. */
export function forgetMedia(): void {
  known.clear();
}
