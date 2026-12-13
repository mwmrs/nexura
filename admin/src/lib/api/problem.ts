import { t } from '../i18n';
import type { MessageKey } from '../i18n/de';

/** Problem type of a sensitive action whose last re-authentication is too old (SPEC §13.3). */
export const REAUTH_REQUIRED = 'urn:nexura:problem:reauth-required';
/** Problem type of a medium that content still refers to (SPEC §11). */
export const MEDIA_IN_USE = 'urn:nexura:problem:media-in-use';

/** Problem types of AI alt texts (#101), each followed by its reason. */
const AI_PROBLEMS: Record<string, MessageKey> = {
  'urn:nexura:problem:ai-not-configured': 'media.aiNoKey',
  'urn:nexura:problem:ai-not-allowed': 'media.aiNotAllowed',
  'urn:nexura:problem:ai-has-alt': 'media.aiHasAlt',
  'urn:nexura:problem:ai-key-invalid': 'media.aiKeyInvalid',
  'urn:nexura:problem:ai-no-credits': 'media.aiNoCredits',
  'urn:nexura:problem:ai-rate-limited': 'media.aiRateLimited',
  'urn:nexura:problem:ai-failed': 'media.aiFailed',
  'urn:nexura:problem:ai-run-state': 'aiRun.stateConflict',
};

export interface FieldError {
  field: string;
  message: string;
}

/** A failed API response (Problem Details, RFC 9457); bodies without one count as `about:blank`. */
export interface Problem {
  status: number;
  type: string;
  errors: FieldError[];
}

export type Outcome<T> =
  { ok: true; data: T; response: Response } | { ok: false; problem: Problem };

/** Reads the problem from a failed response; openapi-fetch hands over the parsed body as `error`. */
export function problemOf(response: Response, error: unknown): Problem {
  const body =
    typeof error === 'object' && error !== null ? (error as Record<string, unknown>) : {};
  const errors = Array.isArray(body.errors)
    ? body.errors.filter(
        (entry): entry is FieldError =>
          typeof entry?.field === 'string' && typeof entry?.message === 'string',
      )
    : [];
  return {
    status: response.status,
    type: typeof body.type === 'string' ? body.type : 'about:blank',
    errors,
  };
}

/** The `If-Match` value for a version from a list or detail response (ApiParams). */
export function ifMatch(version: number): string {
  return `"${version}"`;
}

/** The version from an `ETag` header (ApiParams), e.g. after an ACL change; null without one. */
export function versionOf(response: Response): number | null {
  const match = /^(?:W\/)?"(\d+)"$/.exec(response.headers.get('ETag') ?? '');
  return match ? Number(match[1]) : null;
}

/** The re-authentication page that leads back to {@code path} afterwards. */
export function reauthUrl(path: string): string {
  return '/account/reauth?next=' + encodeURIComponent(path);
}

/**
 * Awaits an openapi-fetch call. A missing re-authentication sends the browser to the re-auth
 * page, which returns to the current admin page; the user then repeats the action.
 */
export async function send<T>(
  call: Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<Outcome<T>> {
  const { data, error, response } = await call;
  if (response.ok) {
    return { ok: true, data: data as T, response };
  }
  const problem = problemOf(response, error);
  if (problem.type === REAUTH_REQUIRED) {
    location.assign(reauthUrl(location.pathname + location.search));
  }
  return { ok: false, problem };
}

/** The general message for a failed action; field errors are shown at their fields. */
export function problemMessage(problem: Problem): string {
  const keys: Record<number, MessageKey> = {
    403: 'error.forbidden',
    404: 'error.notFound',
    409: 'error.conflict',
    412: 'error.conflict',
    413: 'error.tooLarge',
    422: 'error.invalid',
    428: 'error.conflict',
    429: 'error.tooMany',
    503: 'error.busy',
  };
  if (problem.type === REAUTH_REQUIRED) {
    return t('error.reauth');
  }
  if (problem.type === MEDIA_IN_USE) {
    return t('media.inUse');
  }
  const ai = AI_PROBLEMS[problem.type];
  if (ai) {
    return t(ai);
  }
  return t(keys[problem.status] ?? 'error.failed');
}

// The server's rule texts are English (SPEC §21); the common ones get a German text.
const RULES: [RegExp, (match: RegExpMatchArray) => string][] = [
  [/^is required$/, () => 'ist erforderlich.'],
  [/^must not be empty$/, () => 'darf nicht leer sein.'],
  [/^is already used$/, () => 'ist bereits vergeben.'],
  [/^must be an e-mail address$/, () => 'muss eine E-Mail-Adresse sein.'],
  [/^must have at most (\d+) characters$/, (m) => `darf höchstens ${m[1]} Zeichen lang sein.`],
  [/^must not contain control characters$/, () => 'darf keine Steuerzeichen enthalten.'],
  [
    /^cannot be changed for your own account$/,
    () => 'kann am eigenen Konto nicht geändert werden.',
  ],
  [
    /^you cannot deactivate your own account$/,
    () => 'Das eigene Konto kann nicht deaktiviert werden.',
  ],
  [/^you cannot delete your own account$/, () => 'Das eigene Konto kann nicht gelöscht werden.'],
  [
    /^is required, the user still owns content$/,
    () => 'ist erforderlich, weil das Konto noch Inhalte besitzt.',
  ],
  [
    /^must be another active user from contributor up$/,
    () => 'muss ein anderes aktives Konto ab der Rolle Mitwirkender sein.',
  ],
  [/^the account is deactivated$/, () => 'Das Konto ist deaktiviert.'],
  [
    /^only active authors and contributors can have API tokens$/,
    () => 'API-Tokens gibt es nur für aktive Konten mit der Rolle Autor oder Mitwirkender.',
  ],
  [/^must have 1 to 100 characters$/, () => 'muss 1 bis 100 Zeichen lang sein.'],
  [/^must be between 1 and (\d+)$/, (m) => `muss zwischen 1 und ${m[1]} liegen.`],
  [/^the account already has a password$/, () => 'Das Konto hat bereits ein Passwort.'],
  [
    /^must have 1 to 64 letters, digits, dots, hyphens or underscores and start with a letter or digit$/,
    () =>
      'muss 1 bis 64 Buchstaben, Ziffern, Punkte, Binde- oder Unterstriche haben und mit einem Buchstaben oder einer Ziffer beginnen.',
  ],
  [
    /^must consist of lower-case letters, digits and single hyphens \(at most (\d+) characters\)$/,
    (m) =>
      `darf nur Kleinbuchstaben, Ziffern und einzelne Bindestriche enthalten (höchstens ${m[1]} Zeichen).`,
  ],
  [
    /^must not be the category itself or one of its sub-categories$/,
    () => 'darf weder die Kategorie selbst noch eine ihrer Unterkategorien sein.',
  ],
  [/^must refer to existing users$/, () => 'enthält unbekannte Benutzer.'],
  [/^must be an existing category$/, () => 'muss eine vorhandene Kategorie sein.'],
  [/^the page still has child pages$/, () => 'Die Seite hat noch Unterseiten.'],
  [/^refers to an unknown medium$/, () => 'verweist auf ein unbekanntes Medium.'],
  [/^refers to unknown content$/, () => 'verweist auf einen unbekannten Inhalt.'],
  [
    /^refers to an unknown term$/,
    () => 'verweist auf eine unbekannte Kategorie oder ein unbekanntes Schlagwort.',
  ],
  [/^must have at most (\d+) levels$/, (m) => `darf höchstens ${m[1]} Ebenen haben.`],
  [/^must have at most (\d+) entries$/, (m) => `darf höchstens ${m[1]} Einträge haben.`],
  [
    /^must be an http\(s\) or mailto URL or a path$/,
    () => 'muss ein Pfad oder eine Adresse mit http(s) oder mailto sein.',
  ],
  [/^is not offered by the active theme$/, () => 'wird vom aktiven Theme nicht angeboten.'],
  [/^is already used by another menu$/, () => 'ist bereits einem anderen Menü zugeordnet.'],
  [
    /^must be a path like \/old\/page .*$/,
    () =>
      'muss ein Pfad wie /alte/seite sein, ohne Schrägstrich am Ende, Parameter oder Anker; Umlaute als %XX.',
  ],
  [/^is a system path$/, () => 'ist ein Pfad des Systems und kann nicht umgeleitet werden.'],
  [/^must be 301, 302 or 410$/, () => 'muss 301, 302 oder 410 sein.'],
  [/^must be empty for 410$/, () => 'muss bei 410 leer sein.'],
  [
    /^must be a path of this site or an http\(s\) URL$/,
    () => 'muss ein Pfad dieser Website oder eine Adresse mit http(s) sein.',
  ],
  [/^cannot be set$/, () => 'kann nicht gesetzt werden.'],
  [
    /^must be 301 or 302 for a redirect to content$/,
    () => 'muss bei einem Inhalt 301 oder 302 sein.',
  ],
  [/^must be empty for a redirect to content$/, () => 'muss bei einem Inhalt leer sein.'],
  [/^must not lead back to the source$/, () => 'darf nicht wieder zum alten Pfad führen.'],
  [/^must be an image$/, () => 'muss ein Bild sein.'],
  [/^must be public$/, () => 'muss öffentlich sein.'],
  [/^must be a PNG or JPEG image$/, () => 'muss ein PNG- oder JPEG-Bild sein.'],
  [/^must be square$/, () => 'muss quadratisch sein.'],
  [
    /^must be between (\d+) and (\d+) pixels wide and high$/,
    (m) => `muss zwischen ${m[1]} und ${m[2]} Pixel breit und hoch sein.`,
  ],
  // Settings of plugins and themes (SettingsSchema)
  [/^required$/, () => 'ist erforderlich.'],
  [/^unknown setting$/, () => 'ist keine bekannte Einstellung.'],
  [/^must be an integer$/, () => 'muss eine ganze Zahl sein.'],
  [/^must be true or false$/, () => 'muss ja oder nein sein.'],
  [/^must be a string$/, () => 'muss ein Text sein.'],
  [/^must be at least (-?\d+)$/, (m) => `muss mindestens ${m[1]} sein.`],
  [/^must be at most (-?\d+)$/, (m) => `darf höchstens ${m[1]} sein.`],
  [/^must be at most (\d+) characters$/, (m) => `darf höchstens ${m[1]} Zeichen lang sein.`],
  [/^must be one of .*$/, () => 'hat keinen der erlaubten Werte.'],
  [
    /^must be a JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4 or WebM file$/,
    () => 'Erlaubt sind nur JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4 und WebM.',
  ],
  [
    /^must be an MP3, M4A, MP4 or WebM file$/,
    () => 'Dateien dieser Größe dürfen nur MP3, M4A, MP4 oder WebM sein.',
  ],
  [/^is incomplete$/, () => 'Die Datei wurde nicht vollständig übertragen.'],
  [/^must not be larger than ([\d.]+) MB$/, (m) => `Die Datei ist größer als ${m[1]} MB.`],
  [
    /^must not have more than ([\d.]+) megapixels \(WebP: ([\d.]+)\)$/,
    (m) => `Das Bild hat mehr als ${m[1]} Megapixel (WebP: ${m[2]}).`,
  ],
  [
    /^is damaged or does not match its file type$/,
    () => 'Die Datei ist beschädigt oder passt nicht zu ihrem Dateityp.',
  ],
];

/** A German text for a field error; unknown rules keep the server's text. */
export function ruleMessage(message: string): string {
  for (const [pattern, text] of RULES) {
    const match = message.match(pattern);
    if (match) {
      return text(match);
    }
  }
  return message;
}

/** Field errors by field name, ready for the form. */
export function fieldErrors(problem: Problem | null): Record<string, string> {
  const result: Record<string, string> = {};
  for (const error of problem?.errors ?? []) {
    result[error.field] ??= ruleMessage(error.message);
  }
  return result;
}
