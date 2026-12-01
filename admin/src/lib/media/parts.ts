import { api } from '../api/client';
import { send, type Outcome, type Problem } from '../api/problem';
import type { components } from '../api/schema';

// Uploads of large audio and video files in parts (SPEC §11).

type Media = components['schemas']['MediaDetail'];
type MediaVisibility = components['schemas']['MediaVisibility'];

/** The server takes larger files only in parts (nexura.media.max-upload-size). */
export const PARTS_ABOVE = 10 * 1024 * 1024;

/** Pauses before a part is sent again. */
const RETRY_DELAYS = [1000, 4000, 10_000];
/** Completing hashes the whole file; a proxy may give up on the answer before that. */
const COMPLETE_DELAY = 10_000;
const COMPLETE_LIMIT = 5 * 60_000;
const NETWORK: Problem = { status: 0, type: 'about:blank', errors: [] };

/** Large files that are not images or PDFs; those have their own, smaller limit. */
export function goesInParts(file: File): boolean {
  return (
    file.size > PARTS_ABOVE && !file.type.startsWith('image/') && file.type !== 'application/pdf'
  );
}

/**
 * Announces the file, sends its parts one after another and completes it. Network and server
 * errors are tried again; any other failure and an abort discard the upload on the server.
 * Rejects only with the signal's abort.
 */
export async function uploadInParts(
  file: File,
  visibility: MediaVisibility,
  onProgress: (percent: number) => void,
  signal: AbortSignal,
): Promise<Outcome<Media>> {
  const started = await attempt(() =>
    api.POST('/api/v1/media/uploads', {
      body: { filename: file.name, sizeBytes: file.size, visibility },
      signal,
    }),
  );
  if (!started.ok) {
    signal.throwIfAborted();
    return started;
  }
  const { id, partSize } = started.data;
  try {
    const count = Math.ceil(file.size / partSize);
    for (let number = 1; number <= count; number++) {
      const part = await sendPart(
        id,
        number,
        file.slice((number - 1) * partSize, number * partSize),
        signal,
      );
      if (!part.ok) {
        await discard(id);
        return part;
      }
      onProgress(Math.floor((number / count) * 100));
    }
    // From here on the server may finish it: no more abort.
    const completed = await complete(id);
    if (!completed.ok) {
      await discard(id);
    }
    return completed;
  } catch (e) {
    await discard(id);
    throw e;
  }
}

async function sendPart(
  id: string,
  number: number,
  data: Blob,
  signal: AbortSignal,
): Promise<Outcome<unknown>> {
  for (let tries = 0; ; tries++) {
    const result = await attempt(() =>
      api.PUT('/api/v1/media/uploads/{id}/parts/{number}', {
        params: { path: { id, number } },
        headers: { 'Content-Type': 'application/octet-stream' },
        body: '',
        bodySerializer: () => data,
        signal,
      }),
    );
    signal.throwIfAborted();
    const delay = RETRY_DELAYS[tries];
    if (result.ok || delay === undefined || !isTemporary(result.problem)) {
      return result;
    }
    await pause(delay, signal);
  }
}

async function complete(id: string): Promise<Outcome<Media>> {
  const end = Date.now() + COMPLETE_LIMIT;
  for (;;) {
    const result = await attempt(() =>
      api.POST('/api/v1/media/uploads/{id}/complete', { params: { path: { id } } }),
    );
    if (result.ok || !isTemporary(result.problem) || Date.now() >= end) {
      return result;
    }
    await pause(COMPLETE_DELAY);
  }
}

/** Frees the parts at once; otherwise the server does so later. */
async function discard(id: string): Promise<void> {
  await attempt(() => api.DELETE('/api/v1/media/uploads/{id}', { params: { path: { id } } }));
}

async function attempt<T>(
  call: () => Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<Outcome<T>> {
  try {
    return await send(call());
  } catch {
    return { ok: false, problem: NETWORK };
  }
}

function isTemporary(problem: Problem): boolean {
  return problem.status === 0 || problem.status >= 500;
}

function pause(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      signal?.removeEventListener('abort', aborted);
      resolve();
    }, ms);
    function aborted() {
      clearTimeout(timer);
      reject(signal!.reason as Error);
    }
    signal?.addEventListener('abort', aborted, { once: true });
  });
}
