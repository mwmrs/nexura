<script lang="ts">
  import { Dialog } from 'bits-ui';
  import { api } from '../api/client';
  import type { components } from '../api/schema';
  import { t } from '../i18n';
  import { Resource } from '../resource.svelte';
  import { session } from '../session.svelte';
  import Alert from '../ui/Alert.svelte';
  import SearchField from '../ui/SearchField.svelte';
  import MediaGrid from './MediaGrid.svelte';
  import {
    kindOf,
    mayUpload,
    remember,
    typesOf,
    type Media,
    type MediaKind,
    type MediaVisibility,
    type UploadOutcome,
  } from './media';
  import UploadZone from './UploadZone.svelte';

  // Choosing media for the editor and the featured image (SPEC §15), with upload. Search and
  // pages are its own state; the page's query string belongs to the page.

  type MediaList = components['schemas']['MediaList'];

  const SIZE = 24;
  const HINTS = {
    image: 'media.dropImagesHint',
    audio: 'media.dropAudioHint',
    video: 'media.dropVideoHint',
    pdf: 'media.dropHint',
  } as const;

  let {
    open = $bindable(false),
    title,
    multiple = false,
    kind,
    visibility,
    onpick,
  }: {
    open?: boolean;
    title: string;
    multiple?: boolean;
    kind?: MediaKind;
    /** Visibility proposed for uploads, e.g. protected for content that is not public. */
    visibility: MediaVisibility;
    /** The chosen media in the order they were chosen. */
    onpick: (media: Media[]) => void;
  } = $props();

  const list = new Resource<MediaList>();
  let q = $state('');
  let pageNo = $state(1);
  let reloads = $state(0);
  let chosen = $state<Media[]>([]);
  let uploadVisibility = $state<MediaVisibility>('protected');
  const ids = $derived(new Set(chosen.map((media) => media.id)));
  const pages = $derived(list.value ? Math.max(1, Math.ceil(list.value.total / SIZE)) : 1);

  // Every opening starts fresh.
  $effect.pre(() => {
    if (open) {
      chosen = [];
      q = '';
      pageNo = 1;
      uploadVisibility = visibility;
    }
  });

  $effect(() => {
    if (!open) {
      return;
    }
    const search = q;
    const current = pageNo;
    void reloads;
    void list
      .load(() =>
        api.GET('/api/v1/media', {
          params: { query: { kind, q: search || undefined, page: current, size: SIZE } },
        }),
      )
      .then(() => remember(list.value?.items ?? []));
  });

  function toggle(media: Media) {
    if (!multiple) {
      chosen = ids.has(media.id) ? [] : [media];
    } else if (ids.has(media.id)) {
      chosen = chosen.filter((other) => other.id !== media.id);
    } else {
      chosen = [...chosen, media];
    }
  }

  function uploaded(outcomes: UploadOutcome[]) {
    const added = outcomes.flatMap((outcome) =>
      outcome.status === 'failed' || (kind !== undefined && kindOf(outcome.media) !== kind)
        ? []
        : [outcome.media],
    );
    if (added.length > 0) {
      chosen = multiple
        ? [...chosen, ...added.filter((media) => !ids.has(media.id))]
        : [added[added.length - 1]!];
    }
    pageNo = 1;
    reloads++;
  }

  function take() {
    onpick(chosen);
    open = false;
  }
</script>

<Dialog.Root bind:open>
  <Dialog.Portal>
    <Dialog.Overlay class="fixed inset-0 z-40 bg-black/40" />
    <Dialog.Content
      class="fixed top-1/2 left-1/2 z-50 flex max-h-[calc(100%-2rem)] w-[calc(100%-2rem)] max-w-5xl -translate-x-1/2 -translate-y-1/2 flex-col gap-3 overflow-y-auto rounded bg-white p-6 shadow-lg"
    >
      <Dialog.Title class="text-lg font-semibold">{title}</Dialog.Title>
      {#if mayUpload(session.me?.role)}
        <UploadZone
          bind:visibility={uploadVisibility}
          accept={typesOf(kind)}
          hint={t(HINTS[kind ?? 'pdf'])}
          onuploaded={uploaded}
        />
      {/if}
      <SearchField
        value={q}
        onsearch={(value) => {
          q = value;
          pageNo = 1;
        }}
      />
      {#if list.failed}
        <Alert message={t('common.loadFailed')} />
      {:else if list.value}
        <MediaGrid items={list.value.items} selected={ids} onselect={toggle} />
        {#if pages > 1}
          <nav class="flex items-center justify-center gap-3" aria-label={t('pagination.label')}>
            <button
              type="button"
              class="rounded px-2 py-1 hover:bg-gray-100 disabled:opacity-40"
              disabled={pageNo <= 1}
              onclick={() => pageNo--}>{t('media.previous')}</button
            >
            <span class="text-sm"
              >{t('pagination.status', {
                page: String(pageNo),
                pages: String(pages),
                total: String(list.value.total),
              })}</span
            >
            <button
              type="button"
              class="rounded px-2 py-1 hover:bg-gray-100 disabled:opacity-40"
              disabled={pageNo >= pages}
              onclick={() => pageNo++}>{t('media.next')}</button
            >
          </nav>
        {/if}
      {:else}
        <p aria-busy="true">{t('app.loading')}</p>
      {/if}
      <div class="flex items-center justify-end gap-2">
        {#if multiple}
          <span class="mr-auto text-sm text-gray-600" aria-live="polite"
            >{t('media.selected', { count: String(chosen.length) })}</span
          >
        {/if}
        <Dialog.Close type="button" class="rounded px-3 py-1.5 hover:bg-gray-100"
          >{t('common.cancel')}</Dialog.Close
        >
        <button
          type="button"
          class="rounded bg-primary px-3 py-1.5 text-white disabled:opacity-50"
          disabled={chosen.length === 0}
          onclick={take}>{t('media.take')}</button
        >
      </div>
    </Dialog.Content>
  </Dialog.Portal>
</Dialog.Root>
