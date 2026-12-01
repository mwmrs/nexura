<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import { api } from '../lib/api/client';
  import { fieldErrors, problemMessage, ruleMessage } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { ContentDraft } from '../lib/editor/draft.svelte';
  import { mediaIds, type BlockIssue } from '../lib/editor/document';
  import RichText from '../lib/editor/RichText.svelte';
  import { dateTime, idParam } from '../lib/format';
  import { FORMATS } from '../lib/formats';
  import { t } from '../lib/i18n';
  import type { MessageKey } from '../lib/i18n/de';
  import { lookup } from '../lib/media/media';
  import { BASE, type Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import Field from '../lib/ui/Field.svelte';
  import AclDialog from './editor/AclDialog.svelte';
  import FeaturedImage from './editor/FeaturedImage.svelte';
  import TermSection from './editor/TermSection.svelte';
  import NotFound from './NotFound.svelte';

  // The editor for posts and pages (SPEC §15): text, sidebar, autosave and conflict notice.

  type Layout = components['schemas']['Layout'];
  type PageSummary = components['schemas']['ContentSummary'];

  let { router, params, type }: { router: Router; params: { id?: string }; type: 'post' | 'page' } =
    $props();

  const ISSUES: Record<BlockIssue, MessageKey> = {
    embedUrl: 'editor.issue.embedUrl',
    buttonText: 'editor.issue.buttonText',
    buttonUrl: 'editor.issue.buttonUrl',
    htmlEmpty: 'editor.issue.htmlEmpty',
  };
  const STATUSES = ['draft', 'pending', 'published'] as const;
  const VISIBILITIES = ['public', 'members', 'restricted'] as const;

  const role = session.me?.role ?? 'contributor';
  const draft = new ContentDraft(
    untrack(() => type),
    role === 'admin',
  );
  const isNew = untrack(() => params.id === undefined);
  const id = untrack(() => (params.id === undefined ? null : (idParam(params.id) ?? -1)));
  const list = $derived(BASE + (type === 'post' ? '/posts' : '/pages'));

  let layouts = $state<Layout[]>([]);
  let pages = $state<PageSummary[]>([]);
  let aclOpen = $state(false);
  let message = $state('');
  let previewFailed = $state(false);

  const form = $derived(draft.form);
  const detail = $derived(draft.detail);
  const errors = $derived(fieldErrors(draft.problem));
  const bodyErrors = $derived(
    (draft.problem?.errors ?? []).filter((e) => e.field === 'body').map((e) => e.message),
  );
  const permissions = $derived(
    detail?.permissions ?? {
      write: true,
      delete: true,
      publish: role !== 'contributor',
      manageAccess: true,
    },
  );
  const editable = $derived(!draft.readOnly);
  const canManage = $derived(editable && permissions.manageAccess === true);
  // Images uploaded for content that is not public are protected (SPEC §11). An inheriting page
  // may get a restricted source at any time, so it gets the safe default.
  const uploadVisibility = $derived(
    form.visibility === 'public' && !form.aclInherit ? 'public' : 'protected',
  );
  // Public media stay open to guests even in content that is not. Whether an inheriting page is
  // public depends on its parent, so it gets no notice.
  let publicMedia = $state<string[]>([]);
  const guarded = $derived(form.visibility !== 'public' && !form.aclInherit);
  const usedMedia = $derived(
    guarded
      ? [
          ...new Set([
            ...mediaIds(form.body),
            ...(form.featuredMediaId ? [form.featuredMediaId] : []),
          ]),
        ]
          .sort()
          .join(' ')
      : '',
  );
  $effect(() => {
    const ids = usedMedia === '' ? [] : usedMedia.split(' ');
    let current = true;
    void Promise.all(ids.map(lookup)).then((found) => {
      if (current) {
        publicMedia = found.filter((m) => m?.visibility === 'public').map((m) => m!.filename);
      }
    });
    return () => {
      current = false;
    };
  });
  const scheduled = $derived(
    form.status === 'published' &&
      form.publishedAt !== '' &&
      new Date(form.publishedAt).getTime() > Date.now(),
  );
  const generalError = $derived.by(() => {
    const problem = draft.problem;
    if (problem === null || draft.conflict) {
      return '';
    }
    const known = new Set([...Object.keys(errors), 'body']);
    const other = problem.errors.find((e) => !known.has(e.field) || e.field === 'type');
    return other ? ruleMessage(other.message) : problemMessage(problem);
  });

  onMount(() => {
    if (id !== null && id > 0) {
      void draft.load(id);
    }
    void api.GET('/api/v1/themes/active').then(({ data }) => {
      layouts = (type === 'post' ? data?.postLayouts : data?.pageLayouts) ?? [];
    });
    if (type === 'page') {
      void api
        .GET('/api/v1/contents', {
          params: { query: { type: 'page', sort: 'title', dir: 'asc', size: 100 } },
        })
        .then(({ data }) => (pages = (data?.items ?? []).filter((page) => page.id !== id)));
    }
    const beforeUnload = (event: BeforeUnloadEvent) => {
      if (draft.dirty) {
        event.preventDefault();
      }
    };
    addEventListener('beforeunload', beforeUnload);
    router.leaveGuard = () => !draft.dirty || confirm(t('editor.leave'));
    return () => {
      removeEventListener('beforeunload', beforeUnload);
      router.leaveGuard = null;
      // Leaving with back/forward: keep the latest state as autosave.
      void draft.autosave();
      draft.dispose();
    };
  });

  // Autosave follows title, excerpt and text.
  $effect(() => {
    void [form.title, form.excerpt, form.body];
    untrack(() => draft.changed());
  });

  async function save(event?: SubmitEvent) {
    event?.preventDefault();
    message = '';
    const created = draft.id === null;
    if (await draft.save()) {
      if (created) {
        router.navigate(`${list}/${draft.id}`, { replace: true, force: true });
      } else {
        message = t('common.saved');
      }
    }
  }

  async function preview() {
    previewFailed = false;
    // Opened right away: browsers block windows opened after an await.
    const tab = window.open('', '_blank');
    if (tab) {
      tab.opener = null;
    }
    const url = await draft.previewUrl();
    if (url === null) {
      tab?.close();
      previewFailed = true;
    } else if (tab) {
      tab.location.href = url;
    } else {
      window.open(url, '_blank', 'noopener');
    }
  }

  function keydown(event: KeyboardEvent) {
    if ((event.ctrlKey || event.metaKey) && event.key === 's') {
      event.preventDefault();
      void save();
    }
  }

  function setParent(event: Event) {
    const value = (event.currentTarget as HTMLSelectElement).value;
    draft.form.parentId = value === '' ? null : Number(value);
    if (draft.form.parentId === null) {
      draft.form.aclInherit = false;
    }
  }

  const statusLabel = (status: string): string =>
    status === 'published' && scheduled
      ? t('editor.schedule')
      : t(`status.${status}` as MessageKey);
</script>

<svelte:window onkeydown={keydown} />

<p class="mb-2">
  <a href={list} class="text-primary underline">{t('common.backToList')}</a>
</p>

{#if id !== null && id < 0}
  <NotFound />
{:else if draft.loadFailed}
  <Alert message={t('error.notFound')} />
{:else if isNew || detail}
  <form class="grid gap-6 lg:grid-cols-[1fr_20rem]" onsubmit={save} novalidate>
    <div class="min-w-0 space-y-4">
      <h1 class="text-2xl font-semibold">
        {t(isNew ? (type === 'post' ? 'editor.newPost' : 'editor.newPage') : 'editor.edit')}
      </h1>

      {#if draft.conflict}
        <div
          role="alert"
          class="rounded border border-amber-300 bg-amber-50 px-3 py-2 text-amber-900"
        >
          <p class="mb-2">{t('editor.conflict')}</p>
          <button
            type="button"
            class="rounded bg-amber-700 px-3 py-1 text-white"
            onclick={() => draft.id !== null && draft.load(draft.id)}>{t('editor.reload')}</button
          >
        </div>
      {/if}
      {#if draft.offer}
        <div role="status" class="rounded border border-blue-300 bg-blue-50 px-3 py-2">
          <p class="mb-2">{t('editor.autosaveOffer', { time: dateTime(draft.offer.updatedAt) })}</p>
          <div class="flex gap-2">
            <button
              type="button"
              class="rounded bg-primary px-3 py-1 text-white"
              onclick={() => draft.restore()}>{t('editor.restore')}</button
            >
            <button
              type="button"
              class="rounded px-3 py-1 hover:bg-blue-100"
              onclick={() => draft.discard()}>{t('editor.discard')}</button
            >
          </div>
        </div>
      {/if}
      {#if detail?.status === 'trash'}
        <Alert message={t('editor.inTrash')} />
      {:else if draft.readOnly}
        <p role="status" class="rounded bg-gray-100 px-3 py-2">{t('editor.readOnly')}</p>
      {/if}
      {#if draft.htmlBlocked}
        <p
          role="alert"
          class="rounded border border-amber-300 bg-amber-50 px-3 py-2 text-amber-900"
        >
          {t('editor.htmlBlocked')}
        </p>
      {/if}
      <Alert kind="success" {message} />
      <Alert message={generalError} />

      <Field id="content-title" label={t('content.title')} error={errors.title}>
        <input
          id="content-title"
          class="w-full rounded border border-gray-300 px-3 py-2 text-xl"
          disabled={!editable}
          bind:value={draft.form.title}
        />
      </Field>

      {#if draft.legacy}
        <p role="status" class="rounded bg-gray-100 px-3 py-2">{t('editor.legacy')}</p>
      {:else}
        {#key draft.revision}
          <RichText
            content={form.body}
            editable={editable && !draft.htmlBlocked}
            admin={role === 'admin'}
            label={t('editor.text')}
            {uploadVisibility}
            onchange={(doc) => (draft.form.body = doc)}
            onready={(doc) => draft.adopt(doc)}
          />
        {/key}
      {/if}
      {#if draft.issues.length > 0}
        <ul
          role="alert"
          class="list-disc rounded border border-red-300 bg-red-50 py-2 pr-3 pl-8 text-red-800"
        >
          {#each draft.issues as issue (issue)}
            <li>{t(ISSUES[issue])}</li>
          {/each}
        </ul>
      {/if}
      {#if bodyErrors.length > 0}
        <div role="alert" class="rounded border border-red-300 bg-red-50 px-3 py-2 text-red-800">
          <p>{t('editor.bodyInvalid')}</p>
          <details class="mt-1 text-sm">
            <summary>{t('editor.details')}</summary>
            <ul class="font-mono">
              {#each bodyErrors as error, i (i)}
                <li>{error}</li>
              {/each}
            </ul>
          </details>
        </div>
      {/if}
    </div>

    <aside class="space-y-4">
      <section class="rounded border border-gray-200 bg-white p-4">
        <h2 class="mb-3 font-semibold">{t('editor.publish')}</h2>
        <fieldset disabled={!editable}>
          <Field id="content-status" label={t('content.status')} error={errors.status}>
            <select
              id="content-status"
              class="w-full rounded border border-gray-300 px-2 py-1.5"
              bind:value={draft.form.status}
            >
              {#each STATUSES as status (status)}
                <option value={status} disabled={status === 'published' && !permissions.publish}
                  >{statusLabel(status)}</option
                >
              {/each}
              {#if form.status === 'trash'}
                <option value="trash">{t('status.trash')}</option>
              {/if}
            </select>
          </Field>
          {#if permissions.publish}
            <Field
              id="content-published-at"
              label={t('editor.publishedAt')}
              error={errors.publishedAt}
              hint={t('editor.publishedAtHint')}
            >
              <input
                id="content-published-at"
                type="datetime-local"
                class="w-full rounded border border-gray-300 px-2 py-1.5"
                bind:value={draft.form.publishedAt}
              />
            </Field>
          {/if}
          {#if scheduled}
            <p class="mb-3 text-sm">
              {t('editor.scheduledFor', {
                time: dateTime(new Date(form.publishedAt).toISOString()),
              })}
            </p>
          {/if}
        </fieldset>
        <div class="flex flex-wrap items-center gap-3">
          <button
            type="submit"
            class="rounded bg-primary px-4 py-1.5 text-white disabled:opacity-50"
            disabled={!draft.canSave}>{draft.saving ? t('editor.saving') : t('common.save')}</button
          >
          {#if !isNew}
            <button
              type="button"
              class="rounded border border-gray-300 px-4 py-1.5 hover:bg-gray-50 disabled:opacity-50"
              aria-describedby="preview-hint"
              disabled={!draft.canPreview}
              onclick={preview}>{t('editor.preview')}</button
            >
          {/if}
          <span class="text-sm text-gray-600" aria-live="polite">
            {#if draft.autosaveFailed}
              {t('editor.autosaveFailed')}
            {:else if draft.autosavedAt}
              {t('editor.autosaved', { time: dateTime(draft.autosavedAt) })}
            {:else if draft.dirty}
              {t('editor.unsaved')}
            {/if}
          </span>
        </div>
        {#if !isNew}
          <p id="preview-hint" class="mt-2 text-xs text-gray-600">
            {t(draft.offer ? 'editor.previewOffer' : 'editor.previewHint')}
          </p>
          {#if previewFailed}
            <p role="alert" class="mt-1 text-sm text-red-700">{t('editor.previewFailed')}</p>
          {/if}
        {/if}
      </section>

      <section class="rounded border border-gray-200 bg-white p-4">
        <h2 class="mb-3 font-semibold">{t('editor.access')}</h2>
        <fieldset disabled={!canManage}>
          <Field id="content-visibility" label={t('content.visibility')} error={errors.visibility}>
            <select
              id="content-visibility"
              class="w-full rounded border border-gray-300 px-2 py-1.5"
              disabled={form.aclInherit}
              bind:value={draft.form.visibility}
            >
              {#each VISIBILITIES as visibility (visibility)}
                <option value={visibility}>{t(`visibility.${visibility}`)}</option>
              {/each}
            </select>
          </Field>
          {#if publicMedia.length > 0}
            <p class="mb-3 text-sm text-amber-900" role="status">
              {t('editor.publicMedia', { names: publicMedia.join(', ') })}
            </p>
          {/if}
          {#if type === 'page'}
            <Field id="content-parent" label={t('editor.parent')} error={errors.parentId}>
              <select
                id="content-parent"
                class="w-full rounded border border-gray-300 px-2 py-1.5"
                value={form.parentId === null ? '' : String(form.parentId)}
                onchange={setParent}
              >
                <option value="">{t('editor.noParent')}</option>
                {#if form.parentId !== null && !pages.some((page) => page.id === form.parentId)}
                  <option value={String(form.parentId)}>#{form.parentId}</option>
                {/if}
                {#each pages as page (page.id)}
                  <option value={String(page.id)}>{page.title}</option>
                {/each}
              </select>
            </Field>
            <label class="mb-3 flex items-center gap-2">
              <input
                type="checkbox"
                disabled={form.parentId === null}
                bind:checked={draft.form.aclInherit}
              />
              {t('editor.inherit')}
            </label>
            {#if errors.aclInherit}
              <p class="mb-3 text-sm text-red-700">{errors.aclInherit}</p>
            {/if}
          {/if}
        </fieldset>
        {#if draft.id !== null && canManage}
          <button
            type="button"
            class="text-primary hover:underline"
            onclick={() => (aclOpen = true)}>{t('acl.open')}</button
          >
        {:else if draft.id === null}
          <p class="text-sm text-gray-600">{t('acl.afterSave')}</p>
        {/if}
      </section>

      {#if draft.type === 'post'}
        <section class="rounded border border-gray-200 bg-white p-4">
          <Field id="content-format" label={t('editor.contentFormat')} error={errors.format}>
            <select
              id="content-format"
              class="w-full rounded border border-gray-300 px-2 py-1.5"
              disabled={!editable}
              bind:value={draft.form.format}
            >
              <option value="">{t('editor.noFormat')}</option>
              {#each FORMATS as format (format)}
                <option value={format}>{t(`format.${format}`)}</option>
              {/each}
            </select>
          </Field>
        </section>
      {/if}

      {#if layouts.length > 0 || form.layout}
        <section class="rounded border border-gray-200 bg-white p-4">
          <Field id="content-layout" label={t('editor.layout')} error={errors.layout}>
            <select
              id="content-layout"
              class="w-full rounded border border-gray-300 px-2 py-1.5"
              disabled={!editable}
              bind:value={draft.form.layout}
            >
              <option value="">{t('editor.defaultLayout')}</option>
              {#if form.layout && !layouts.some((layout) => layout.name === form.layout)}
                <option value={form.layout}
                  >{t('editor.unknownLayout', { name: form.layout })}</option
                >
              {/if}
              {#each layouts as layout (layout.name)}
                <option value={layout.name}>{layout.label}</option>
              {/each}
            </select>
          </Field>
        </section>
      {/if}

      <FeaturedImage
        bind:value={draft.form.featuredMediaId}
        disabled={!editable}
        visibility={uploadVisibility}
        error={errors.featuredMediaId}
      />

      {#if type === 'post'}
        <section class="rounded border border-gray-200 bg-white p-4">
          {#key draft.revision}
            <TermSection
              bind:termIds={draft.form.termIds}
              canCreate={role === 'admin' || role === 'editor'}
              disabled={!editable}
              error={errors.termIds}
            />
          {/key}
        </section>
      {/if}

      <section class="rounded border border-gray-200 bg-white p-4">
        <fieldset disabled={!editable}>
          <Field id="content-excerpt" label={t('editor.excerpt')} error={errors.excerpt}>
            <textarea
              id="content-excerpt"
              rows="3"
              class="w-full rounded border border-gray-300 px-3 py-1.5"
              bind:value={draft.form.excerpt}></textarea>
          </Field>
          <Field
            id="content-slug"
            label={t('editor.slug')}
            error={errors.slug}
            hint={t('term.slugHint')}
          >
            <input
              id="content-slug"
              class="w-full rounded border border-gray-300 px-3 py-1.5"
              bind:value={draft.form.slug}
            />
          </Field>
          {#if type === 'page'}
            <Field id="content-order" label={t('editor.menuOrder')} error={errors.menuOrder}>
              <input
                id="content-order"
                type="number"
                class="w-full rounded border border-gray-300 px-3 py-1.5"
                bind:value={draft.form.menuOrder}
              />
            </Field>
          {/if}
          <label class="flex items-center gap-2">
            <input type="checkbox" bind:checked={draft.form.commentsEnabled} />
            {t('editor.comments')}
          </label>
        </fieldset>
      </section>

      <section class="rounded border border-gray-200 bg-white p-4">
        <details>
          <summary class="cursor-pointer font-semibold">{t('editor.seo')}</summary>
          <fieldset class="mt-3" disabled={!editable}>
            <Field id="seo-title" label={t('editor.seoTitle')} error={errors['seo.title']}>
              <input
                id="seo-title"
                class="w-full rounded border border-gray-300 px-3 py-1.5"
                bind:value={draft.form.seo.title}
              />
            </Field>
            <Field
              id="seo-description"
              label={t('editor.seoDescription')}
              error={errors['seo.description']}
            >
              <textarea
                id="seo-description"
                rows="3"
                class="w-full rounded border border-gray-300 px-3 py-1.5"
                bind:value={draft.form.seo.description}></textarea>
            </Field>
            <Field
              id="seo-canonical"
              label={t('editor.seoCanonical')}
              error={errors['seo.canonical']}
            >
              <input
                id="seo-canonical"
                class="w-full rounded border border-gray-300 px-3 py-1.5"
                bind:value={draft.form.seo.canonical}
              />
            </Field>
            <label class="flex items-center gap-2">
              <input type="checkbox" bind:checked={draft.form.seo.noindex} />
              {t('editor.seoNoindex')}
            </label>
          </fieldset>
        </details>
      </section>
    </aside>
  </form>

  {#if draft.id !== null}
    <AclDialog
      bind:open={aclOpen}
      contentId={draft.id}
      version={draft.version}
      inherited={form.aclInherit}
      onversion={(version) => (draft.version = version)}
    />
  {/if}
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}
