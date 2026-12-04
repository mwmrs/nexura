<script lang="ts">
  import { api } from '../api/client';
  import type { components } from '../api/schema';
  import { dateTime } from '../format';
  import { t } from '../i18n';
  import { Resource } from '../resource.svelte';
  import { BASE } from '../router.svelte';
  import Tile from './Tile.svelte';

  type List = components['schemas']['ContentList'];
  type Summary = components['schemas']['ContentSummary'];

  let { userId }: { userId: number } = $props();

  const SIZE = 5;
  const recent = new Resource<List>();
  const drafts = new Resource<List>();

  $effect(() => {
    void recent.load(() =>
      api.GET('/api/v1/contents', {
        params: { query: { sort: 'updatedAt', dir: 'desc', size: SIZE } },
      }),
    );
    void drafts.load(() =>
      api.GET('/api/v1/contents', {
        params: {
          query: { author: userId, status: 'draft', sort: 'updatedAt', dir: 'desc', size: SIZE },
        },
      }),
    );
  });

  function href(item: Summary): string {
    return `${BASE}/${item.type === 'post' ? 'posts' : 'pages'}/${item.id}`;
  }
</script>

{#snippet list(items: Summary[], empty: string)}
  {#if items.length === 0}
    <p class="text-sm text-gray-600">{empty}</p>
  {:else}
    <ul class="space-y-1 text-sm">
      {#each items as item (item.id)}
        <li class="flex justify-between gap-3">
          <a class="text-primary truncate hover:underline" href={href(item)}
            >{item.title || t('content.untitled')}</a
          >
          <span class="shrink-0 text-gray-600">{dateTime(item.updatedAt)}</span>
        </li>
      {/each}
    </ul>
  {/if}
{/snippet}

<Tile id="tile-recent" title={t('overview.recent')}>
  {#if recent.value}
    {@render list(recent.value.items, t('overview.noRecent'))}
  {:else if recent.failed}
    <p class="text-sm text-red-800">{t('overview.loadFailed')}</p>
  {/if}
</Tile>

<Tile id="tile-drafts" title={t('overview.drafts')}>
  {#if drafts.value}
    {@render list(drafts.value.items, t('overview.noDrafts'))}
    {#if drafts.value.total > SIZE}
      <!-- The lists are per type, the tile mixes posts and pages. -->
      <p class="mt-2 flex gap-4 text-sm">
        <a class="text-primary hover:underline" href="{BASE}/posts?status=draft&author={userId}"
          >{t('overview.allPostDrafts')}</a
        >
        <a class="text-primary hover:underline" href="{BASE}/pages?status=draft&author={userId}"
          >{t('overview.allPageDrafts')}</a
        >
      </p>
    {/if}
  {:else if drafts.failed}
    <p class="text-sm text-red-800">{t('overview.loadFailed')}</p>
  {/if}
</Tile>
