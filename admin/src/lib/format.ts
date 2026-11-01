const DATE_TIME = new Intl.DateTimeFormat('de-DE', { dateStyle: 'medium', timeStyle: 'short' });

/** A timestamp from the API (ISO 8601) for display; empty for none. */
export function dateTime(value: unknown): string {
  if (typeof value !== 'string' || value === '') {
    return '';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : DATE_TIME.format(date);
}

/** A positive integer from a query parameter, else undefined. */
export function idParam(value: string | null): number | undefined {
  return value !== null && /^[1-9]\d{0,14}$/.test(value) ? Number(value) : undefined;
}

/** One of the allowed values from a query parameter, else undefined. */
export function oneOf<T extends string>(
  value: string | null,
  allowed: readonly T[],
): T | undefined {
  return (allowed as readonly (string | null)[]).includes(value) ? (value as T) : undefined;
}

function pad(value: number): string {
  return String(value).padStart(2, '0');
}

/** A timestamp from the API as value of a `datetime-local` input in local time; empty for none. */
export function localInput(value: unknown): string {
  if (typeof value !== 'string' || value === '') {
    return '';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return '';
  }
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}`
  );
}

/** The value of a `datetime-local` input (local time) as ISO timestamp; undefined for none. */
export function fromLocalInput(value: string): string | undefined {
  if (value === '') {
    return undefined;
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString();
}
