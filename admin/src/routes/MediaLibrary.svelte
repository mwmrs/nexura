<script lang="ts">
  import { api } from '../lib/api/client';
  import type { components } from '../lib/api/schema';
  import { idParam, oneOf } from '../lib/format';
  import { t } from '../lib/i18n';
  import MediaGrid from '../lib/media/MediaGrid.svelte';
  import {
    ALL_TYPES,
    mayManage,
    mayUpload,
    remember,
    setAiAllowed,
    type Media,
    type MediaQuery,
    type UploadOutcome,
  } from '../lib/media/media';
  import { problemMessage } from '../lib/api/problem';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import UploadZone from '../lib/media/UploadZone.svelte';
  import { Resource } from '../lib/resource.svelte';
  import { BASE, type Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';
  import MediaDialog from './media/MediaDialog.svelte';

  // The media library (SPEC §15): grid with filters, upload and the dialog of a medium.

  type MediaList = components['schemas']['MediaList'];

  const SIZE = 30;
  const KINDS = ['image', 'audio', 'video', 'pdf'] as const;
  const VISIBILITIES = ['public', 'protected'] as const;
  const AI = ['allowed', 'denied'] as const;
  const ALT = ['missing', 'ai'] as const;

  let { router }: { router: Router } = $props();

  const filter = $derived({
    kind: oneOf(router.query.get('kind'), KINDS),
    visibility: oneOf(router.query.get('visibility'), VISIBILITIES),
    q: router.query.get('q') ?? '',
    ai: oneOf(router.query.get('ai'), AI),
    alt: oneOf(router.query.get('alt'), ALT),
    stock: router.query.get('stock') === '1',
    page: idParam(router.query.get('page')) ?? 1,
  });
  // The same filter as the API expects it, for the list and for changing all matches.
  const query = $derived<MediaQuery>({
    kind: filter.kind,
    visibility: filter.visibility,
    q: filter.q || undefined,
    aiAllowed: filter.ai === undefined ? undefined : filter.ai === 'allowed',
    altMissing: filter.alt === 'missing' ? true : undefined,
    altAi: filter.alt === 'ai' ? true : undefined,
    stock: filter.stock || undefined,
  });
  const manager = $derived(mayManage(session.me?.role));
  // Choosing media for AI processing (#101): null while the tiles open the dialog.
  let chosen = $state<Set<string> | null>(null);
  let allAction = $state(true);
  let allOpen = $state(false);
  let failure = $state('');
  const list = new Resource<MediaList>();
  let uploadVisibility = $state(session.me?.defaultMediaVisibility ?? 'protected');
  let reloads = $state(0);
  let message = $state('');
  let opened = $state<Media | null>(null);
  let dialogOpen = $state(false);

  $effect(() => {
    const current = query;
    const page = filter.page;
    void reloads;
    void list
      .load(() => api.GET('/api/v1/media', { params: { query: { ...current, page, size: SIZE } } }))
      .then(() => remember(list.value?.items ?? []));
  });

  function select(name: 'kind' | 'visibility' | 'ai' | 'alt') {
    return (event: Event) =>
      router.setQuery({
        [name]: (event.currentTarget as HTMLSelectElement).value || null,
        page: null,
      });
  }

  function toggle(media: Media) {
    if (!chosen) {
      return;
    }
    const next = new Set(chosen);
    if (!next.delete(media.id)) {
      next.add(media.id);
    }
    chosen = next;
  }

  async function changeAi(allowed: boolean, ids: string[] | 'all') {
    failure = '';
    const outcome = await setAiAllowed(allowed, ids, query);
    if (!outcome.ok) {
      failure = problemMessage(outcome.problem);
      return;
    }
    const count = outcome.data.changed;
    message =
      count === 1 ? t('media.aiChangedOne') : t('media.aiChanged', { count: String(count) });
    if (ids !== 'all') {
      chosen = new Set();
    }
    reloads++;
  }

  function open(media: Media) {
    opened = media;
    message = '';
    dialogOpen = true;
  }

  function uploaded(outcomes: UploadOutcome[]) {
    if (outcomes.some((outcome) => outcome.status !== 'failed')) {
      message = '';
      reloads++;
    }
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('media.title')}</h1>
  {#if session.me?.role === 'admin'}
    <a href="{BASE}/media/ai" class="text-primary underline">{t('media.aiRunLink')}</a>
  {/if}
</div>

{#if mayUpload(session.me?.role)}
  <div class="mb-4">
    <UploadZone
      bind:visibility={uploadVisibility}
      accept={ALL_TYPES}
      hint={t('media.dropHint')}
      onuploaded={uploaded}
    />
  </div>
{/if}

<div class="mb-4 flex flex-wrap items-end gap-3">
  <label class="flex flex-col text-sm">
    {t('media.kind')}
    <select
      class="rounded border border-gray-300 px-2 py-1.5"
      value={filter.kind ?? ''}
      onchange={select('kind')}
    >
      <option value="">{t('common.all')}</option>
      <option value="image">{t('media.images')}</option>
      <option value="audio">{t('media.audios')}</option>
      <option value="video">{t('media.videos')}</option>
      <option value="pdf">{t('media.pdfs')}</option>
    </select>
  </label>
  <label class="flex flex-col text-sm">
    {t('media.visibility')}
    <select
      class="rounded border border-gray-300 px-2 py-1.5"
      value={filter.visibility ?? ''}
      onchange={select('visibility')}
    >
      <option value="">{t('common.all')}</option>
      <option value="public">{t('media.public')}</option>
      <option value="protected">{t('media.protected')}</option>
    </select>
  </label>
  <label class="flex flex-col text-sm">
    {t('media.ai')}
    <select
      class="rounded border border-gray-300 px-2 py-1.5"
      value={filter.ai ?? ''}
      onchange={select('ai')}
    >
      <option value="">{t('common.all')}</option>
      <option value="allowed">{t('media.aiAllowedFilter')}</option>
      <option value="denied">{t('media.aiDeniedFilter')}</option>
    </select>
  </label>
  <label class="flex flex-col text-sm">
    {t('media.altFilter')}
    <select
      class="rounded border border-gray-300 px-2 py-1.5"
      value={filter.alt ?? ''}
      onchange={select('alt')}
    >
      <option value="">{t('common.all')}</option>
      <option value="missing">{t('media.altMissing')}</option>
      <option value="ai">{t('media.altByAi')}</option>
    </select>
  </label>
  <label class="flex items-center gap-2 py-1.5 text-sm" title={t('media.stockHint')}>
    <input
      type="checkbox"
      checked={filter.stock}
      onchange={(event) =>
        router.setQuery({
          stock: (event.currentTarget as HTMLInputElement).checked ? '1' : null,
          page: null,
        })}
    />
    {t('media.stockOnly')}
  </label>
  <div class="grow">
    <SearchField
      value={filter.q}
      onsearch={(value) => router.setQuery({ q: value, page: null }, { replace: true })}
    />
  </div>
</div>

<Alert kind="success" {message} />
<Alert message={failure} />

{#if manager && list.value}
  <div class="mb-4 flex flex-wrap items-center gap-2 text-sm">
    {#if chosen}
      <span>{t('media.selected', { count: String(chosen.size) })}</span>
      <button
        type="button"
        class="rounded border border-gray-300 px-3 py-1 hover:bg-gray-100 disabled:opacity-50"
        disabled={chosen.size === 0}
        onclick={() => chosen && changeAi(true, [...chosen])}>{t('media.aiAllowSelected')}</button
      >
      <button
        type="button"
        class="rounded border border-gray-300 px-3 py-1 hover:bg-gray-100 disabled:opacity-50"
        disabled={chosen.size === 0}
        onclick={() => chosen && changeAi(false, [...chosen])}>{t('media.aiDenySelected')}</button
      >
      <button
        type="button"
        class="rounded px-3 py-1 hover:bg-gray-100"
        onclick={() => (chosen = null)}>{t('media.chooseEnd')}</button
      >
    {:else}
      <button
        type="button"
        class="rounded border border-gray-300 px-3 py-1 hover:bg-gray-100"
        onclick={() => (chosen = new Set())}>{t('media.choose')}</button
      >
    {/if}
    {#if list.value.total > 0}
      <button
        type="button"
        class="rounded px-3 py-1 hover:bg-gray-100"
        onclick={() => {
          allAction = true;
          allOpen = true;
        }}>{t('media.aiAllowAll')}</button
      >
      <button
        type="button"
        class="rounded px-3 py-1 hover:bg-gray-100"
        onclick={() => {
          allAction = false;
          allOpen = true;
        }}>{t('media.aiDenyAll')}</button
      >
    {/if}
  </div>
{/if}

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <MediaGrid items={list.value.items} selected={chosen} onselect={chosen ? toggle : open} />
  <Pagination {router} total={list.value.total} page={list.value.page} size={list.value.size} />
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}

<MediaDialog
  bind:open={dialogOpen}
  media={opened}
  onchanged={(text) => {
    message = text;
    reloads++;
  }}
/>

<ConfirmDialog
  bind:open={allOpen}
  title={t(allAction ? 'media.aiAllowAllConfirm' : 'media.aiDenyAllConfirm', {
    count: String(list.value?.total ?? 0),
  })}
  text={t('media.aiAllText')}
  confirmLabel={allAction ? t('media.aiAllowSelected') : t('media.aiDenySelected')}
  onconfirm={() => changeAi(allAction, 'all')}
/>
