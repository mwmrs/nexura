import type { JSONContent } from '@tiptap/core';
import { api } from '../api/client';
import { ifMatch, send, type Problem } from '../api/problem';
import type { components } from '../api/schema';
import type { ContentFormat } from '../formats';
import { fromLocalInput, localInput } from '../format';
import { session } from '../session.svelte';
import { blockIssues, hasHtmlBlock } from './document';

type Detail = components['schemas']['ContentDetail'];
type Autosave = components['schemas']['Autosave'];
type Input = components['schemas']['ContentInput'];
export type ContentType = 'post' | 'page';
/** `published` with a future time becomes `scheduled` on the server. */
export type FormStatus = 'draft' | 'pending' | 'published' | 'trash';

export interface Form {
  title: string;
  slug: string;
  excerpt: string;
  /** Null until the text is edited when the content has none, e.g. imported HTML. */
  body: JSONContent | null;
  status: FormStatus;
  visibility: 'public' | 'members' | 'restricted';
  aclInherit: boolean;
  parentId: number | null;
  menuOrder: number;
  layout: string;
  /** Empty for an ordinary news item without a label; posts only. */
  format: ContentFormat | '';
  commentsEnabled: boolean;
  seo: { title: string; description: string; canonical: string; noindex: boolean };
  /** Public ID of the featured image. */
  featuredMediaId: string | null;
  /** Value of a datetime-local input; empty for none. */
  publishedAt: string;
  termIds: number[];
}

/** Status codes of a save that lost against a newer version (stale, missing If-Match). */
const CONFLICTS = [409, 412, 428];

export function emptyForm(): Form {
  return {
    title: '',
    slug: '',
    excerpt: '',
    body: null,
    status: 'draft',
    visibility: session.me?.defaultVisibility ?? 'members',
    aclInherit: false,
    parentId: null,
    menuOrder: 0,
    layout: '',
    format: '',
    commentsEnabled: true,
    seo: { title: '', description: '', canonical: '', noindex: false },
    featuredMediaId: null,
    publishedAt: '',
    termIds: [],
  };
}

function formOf(detail: Detail): Form {
  return {
    title: detail.title,
    slug: detail.slug,
    excerpt: detail.excerpt ?? '',
    body: (detail.body as JSONContent | undefined) ?? null,
    status: detail.status === 'scheduled' ? 'published' : detail.status,
    visibility: detail.visibility,
    aclInherit: detail.aclInherit,
    parentId: detail.parentId ?? null,
    menuOrder: detail.menuOrder,
    layout: detail.layout ?? '',
    format: detail.format ?? '',
    commentsEnabled: detail.commentsEnabled,
    seo: {
      title: detail.seo.title ?? '',
      description: detail.seo.description ?? '',
      canonical: detail.seo.canonical ?? '',
      noindex: detail.seo.noindex ?? false,
    },
    featuredMediaId: detail.featuredMediaId ?? null,
    publishedAt: localInput(detail.publishedAt),
    termIds: [...detail.termIds],
  };
}

function snapshot(form: Form): string {
  return JSON.stringify(form);
}

/** The part of the form that autosave keeps (SPEC §5.2). */
function autosaveKey(form: { title: string; excerpt: string; body: JSONContent | null }): string {
  return JSON.stringify([form.title, form.excerpt, form.body]);
}

function optional(value: string): string | undefined {
  const trimmed = value.trim();
  return trimmed === '' ? undefined : trimmed;
}

/**
 * The state of the content editor: the form, the version for `If-Match`, autosave and
 * conflicts. Each save sends every field, because the API clears omitted ones.
 */
export class ContentDraft {
  id = $state<number | null>(null);
  detail = $state.raw<Detail | null>(null);
  form = $state<Form>(emptyForm());
  /** The version for the next change; ACL changes raise it without touching the form. */
  version = $state(0);
  /** Raised when the text is replaced from outside (load, restore), so the editor reloads it. */
  revision = $state(0);
  problem = $state.raw<Problem | null>(null);
  conflict = $state(false);
  loadFailed = $state(false);
  saving = $state(false);
  /** An autosaved state that differs from the stored content; the user restores or discards it. */
  offer = $state.raw<Autosave | null>(null);
  autosavedAt = $state<string | null>(null);
  autosaveFailed = $state(false);

  #saved = $state(snapshot(emptyForm()));
  #autosaved = autosaveKey(emptyForm());
  #timer: ReturnType<typeof setTimeout> | undefined;
  #pending: Promise<void> = Promise.resolve();

  constructor(
    readonly type: ContentType,
    readonly admin: boolean,
    readonly autosaveDelay = 3000,
  ) {}

  get dirty(): boolean {
    return snapshot(this.form) !== this.#saved;
  }

  /** Imported HTML that the editor cannot show yet (SPEC §7.3); the text stays untouched. */
  get legacy(): boolean {
    return this.detail?.legacyBody === true;
  }

  /** An html block from an admin; others can neither save nor autosave it (DocumentSchema). */
  get htmlBlocked(): boolean {
    return !this.admin && hasHtmlBlock(this.form.body);
  }

  get readOnly(): boolean {
    return (
      this.detail !== null &&
      (this.detail.permissions.write !== true || this.detail.status === 'trash')
    );
  }

  /** An open autosave offer would show in the preview; the user decides on it first. */
  get canPreview(): boolean {
    return this.id !== null && this.detail?.permissions.write === true && this.offer === null;
  }

  get issues() {
    return blockIssues(this.form.body);
  }

  get canSave(): boolean {
    return !this.readOnly && !this.htmlBlocked && !this.saving && this.issues.length === 0;
  }

  async load(id: number): Promise<void> {
    clearTimeout(this.#timer);
    this.id = id;
    const path = { path: { id } };
    const [content, autosave] = await Promise.all([
      api.GET('/api/v1/contents/{id}', { params: path }),
      api.GET('/api/v1/contents/{id}/autosave', { params: path }),
    ]);
    if (!content.response.ok || !content.data) {
      this.loadFailed = true;
      return;
    }
    this.loadFailed = false;
    this.#fill(content.data);
    this.revision++;
    const saved = autosave.response.status === 200 ? (autosave.data ?? null) : null;
    this.offer =
      saved !== null &&
      autosaveKey({
        title: saved.title,
        excerpt: saved.excerpt ?? '',
        body: saved.body ?? null,
      }) !== autosaveKey(this.form)
        ? saved
        : null;
  }

  #fill(detail: Detail): void {
    this.detail = detail;
    this.version = detail.version;
    this.form = formOf(detail);
    this.#saved = snapshot(this.form);
    this.#autosaved = autosaveKey(this.form);
    this.conflict = false;
    this.problem = null;
  }

  input(): Input {
    const form = this.form;
    return {
      type: this.type,
      title: form.title.trim(),
      slug: optional(form.slug),
      excerpt: optional(form.excerpt),
      body: (form.body ?? undefined) as Input['body'],
      status: form.status,
      visibility: form.visibility,
      aclInherit: this.type === 'page' ? form.aclInherit : undefined,
      parentId: this.type === 'page' ? (form.parentId ?? undefined) : undefined,
      menuOrder: form.menuOrder,
      layout: optional(form.layout),
      format: this.type === 'post' && form.format ? form.format : undefined,
      commentsEnabled: form.commentsEnabled,
      seo: {
        title: optional(form.seo.title),
        description: optional(form.seo.description),
        canonical: optional(form.seo.canonical),
        noindex: form.seo.noindex,
      },
      featuredMediaId: form.featuredMediaId ?? undefined,
      // The input has minutes only; an unchanged time keeps its seconds.
      publishedAt:
        this.detail?.publishedAt && form.publishedAt === localInput(this.detail.publishedAt)
          ? this.detail.publishedAt
          : fromLocalInput(form.publishedAt),
      termIds: form.termIds,
    };
  }

  /** Creates or updates the content; true on success. A conflict keeps the text as autosave. */
  async save(): Promise<boolean> {
    if (!this.canSave) {
      return false;
    }
    clearTimeout(this.#timer);
    // An autosave that lands after the save would bring back the state the save discarded.
    await this.#pending;
    this.saving = true;
    const sent = snapshot(this.form);
    const body = this.input();
    try {
      const outcome =
        this.id === null
          ? await send(api.POST('/api/v1/contents', { body }))
          : await send(
              api.PUT('/api/v1/contents/{id}', {
                params: { path: { id: this.id }, header: { 'If-Match': ifMatch(this.version) } },
                body,
              }),
            );
      if (outcome.ok) {
        const detail = outcome.data;
        if (snapshot(this.form) === sent) {
          // The text editor keeps running, so its own form of the text stays: the server's JSON
          // has another key order (jsonb) and would make the editor's next update look unsaved.
          const body = this.form.body;
          this.#fill(detail);
          this.adopt(body);
        } else {
          // Typed on while saving: keep the newer input, it is still unsaved.
          this.detail = detail;
          this.version = detail.version;
          this.#saved = sent;
          this.#autosaved = autosaveKey(JSON.parse(sent) as Form);
          this.problem = null;
        }
        this.id = detail.id;
        this.offer = null;
        return true;
      }
      this.problem = outcome.problem;
      if (CONFLICTS.includes(outcome.problem.status)) {
        this.conflict = true;
        await this.autosave();
      }
      return false;
    } finally {
      this.saving = false;
    }
  }

  /** Called on every change of title, excerpt or text; autosaves after a pause. */
  changed(): void {
    clearTimeout(this.#timer);
    if (this.id !== null && autosaveKey(this.form) !== this.#autosaved) {
      this.#timer = setTimeout(() => void this.autosave(), this.autosaveDelay);
    }
  }

  /** Stores title, excerpt and text now if they changed; runs one request at a time. */
  autosave(): Promise<void> {
    clearTimeout(this.#timer);
    this.#pending = this.#pending.then(() => this.#autosave());
    return this.#pending;
  }

  async #autosave(): Promise<void> {
    const id = this.id;
    const { title, excerpt, body } = this.form;
    const key = autosaveKey(this.form);
    if (
      id === null ||
      key === this.#autosaved ||
      this.readOnly ||
      this.htmlBlocked ||
      this.legacy
    ) {
      return;
    }
    if (title.trim() === '') {
      return;
    }
    const outcome = await send(
      api.PUT('/api/v1/contents/{id}/autosave', {
        params: { path: { id } },
        body: {
          title: title.trim(),
          excerpt: optional(excerpt),
          body: (body ?? undefined) as Input['body'],
        },
      }),
    );
    this.autosaveFailed = !outcome.ok;
    if (outcome.ok) {
      this.#autosaved = key;
      this.autosavedAt = outcome.data?.updatedAt ?? null;
    }
  }

  /**
   * Autosaves the latest text, then asks for a preview address (SPEC §8.1). The preview shows
   * title, excerpt and text of the autosave and everything else as stored; null on failure.
   */
  async previewUrl(): Promise<string | null> {
    const id = this.id;
    if (id === null || !this.canPreview) {
      return null;
    }
    await this.autosave();
    const outcome = await send(
      api.POST('/api/v1/contents/{id}/preview-token', { params: { path: { id } } }),
    );
    return outcome.ok ? outcome.data.url : null;
  }

  /**
   * The editor's own form of the text it was given (load, restore, save). It can differ from the
   * stored JSON (mark order, dropped null attributes) without being a change, so it replaces the
   * text in the saved and autosaved states it matched.
   */
  adopt(doc: JSONContent | null): void {
    const given = JSON.stringify(this.form.body);
    const saved = JSON.parse(this.#saved) as Form;
    if (JSON.stringify(saved.body) === given) {
      saved.body = doc;
      this.#saved = snapshot(saved);
    }
    const [title, excerpt, body] = JSON.parse(this.#autosaved) as [
      string,
      string,
      JSONContent | null,
    ];
    if (JSON.stringify(body) === given) {
      this.#autosaved = autosaveKey({ title, excerpt, body: doc });
    }
    this.form.body = doc;
  }

  /** Takes over the offered autosave as unsaved changes. */
  restore(): void {
    const offer = this.offer;
    if (offer === null) {
      return;
    }
    this.form.title = offer.title;
    this.form.excerpt = offer.excerpt ?? '';
    this.form.body = (offer.body as JSONContent | undefined) ?? this.form.body;
    this.#autosaved = autosaveKey(this.form);
    this.offer = null;
    this.revision++;
  }

  async discard(): Promise<void> {
    if (this.id !== null && this.offer !== null) {
      this.offer = null;
      await send(
        api.DELETE('/api/v1/contents/{id}/autosave', { params: { path: { id: this.id } } }),
      );
    }
  }

  dispose(): void {
    clearTimeout(this.#timer);
  }
}
