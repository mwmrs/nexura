<script lang="ts">
  import { api } from '../lib/api/client';
  import type { components } from '../lib/api/schema';
  import { idParam, oneOf } from '../lib/format';
  import { t } from '../lib/i18n';
  import MediaGrid from '../lib/media/MediaGrid.svelte';
  import {
    ALL_TYPES,
    mayUpload,
    remember,
    type Media,
    type UploadOutcome,
  } from '../lib/media/media';
  import UploadZone from '../lib/media/UploadZone.svelte';
  import { Resource } from '../lib/resource.svelte';
  import type { Router } from '../lib/router.svelte';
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

  let { router }: { router: Router } = $props();

  const filter = $derived({
    kind: oneOf(router.query.get('kind'), KINDS),
    visibility: oneOf(router.query.get('visibility'), VISIBILITIES),
    q: router.query.get('q') ?? '',
    page: idParam(router.query.get('page')) ?? 1,
  });
  const list = new Resource<MediaList>();
  let uploadVisibility = $state(session.me?.defaultMediaVisibility ?? 'protected');
  let reloads = $state(0);
  let message = $state('');
  let opened = $state<Media | null>(null);
  let dialogOpen = $state(false);

  $effect(() => {
    const { kind, visibility, q, page } = filter;
    void reloads;
    void list
      .load(() =>
        api.GET('/api/v1/media', {
          params: { query: { kind, visibility, q: q || undefined, page, size: SIZE } },
        }),
      )
      .then(() => remember(list.value?.items ?? []));
  });

  function select(name: 'kind' | 'visibility') {
    return (event: Event) =>
      router.setQuery({
        [name]: (event.currentTarget as HTMLSelectElement).value || null,
        page: null,
      });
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

<h1 class="mb-4 text-2xl font-semibold">{t('media.title')}</h1>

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
  <div class="grow">
    <SearchField
      value={filter.q}
      onsearch={(value) => router.setQuery({ q: value, page: null }, { replace: true })}
    />
  </div>
</div>

<Alert kind="success" {message} />

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <MediaGrid items={list.value.items} onselect={open} />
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
