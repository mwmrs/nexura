<script lang="ts">
  import { api } from '../lib/api/client';
  import type { components } from '../lib/api/schema';
  import { t } from '../lib/i18n';
  import ContentStats from '../lib/overview/ContentStats.svelte';
  import MediaStats from '../lib/overview/MediaStats.svelte';
  import RecentContent from '../lib/overview/RecentContent.svelte';
  import SiteStats from '../lib/overview/SiteStats.svelte';
  import SystemStats from '../lib/overview/SystemStats.svelte';
  import UserStats from '../lib/overview/UserStats.svelte';
  import { pluginComponent } from '../lib/plugins/pages';
  import { Resource } from '../lib/resource.svelte';
  import { session } from '../lib/session.svelte';

  const overview = new Resource<components['schemas']['Overview']>();

  $effect(() => {
    void overview.load(() => api.GET('/api/v1/overview'));
  });

  // Tiles of enabled plugins' admin pages; a tile that fails to load is left out.
  const tiles = $derived(
    (session.me?.pluginPages ?? []).flatMap((page) => {
      const load = page.tile ? pluginComponent(page.plugin, page.tile) : undefined;
      return load ? [{ key: `${page.plugin}/${page.path}`, load }] : [];
    }),
  );
</script>

<h1 class="mb-4 text-2xl font-semibold">{t('overview.title')}</h1>
<p>{t('overview.welcome', { name: session.me?.displayName ?? '' })}</p>

{#if overview.failed}
  <p role="alert" class="mt-4 text-red-800">{t('overview.loadFailed')}</p>
{/if}

<div class="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
  {#if overview.value}
    {@const data = overview.value}
    <div class="sm:col-span-2">
      <ContentStats posts={data.posts} pages={data.pages} />
    </div>
    <MediaStats media={data.media} admin={data.system !== undefined} />
  {/if}
  {#if session.me}
    <RecentContent userId={session.me.id} />
  {/if}
  {#if overview.value}
    {@const data = overview.value}
    <SiteStats terms={data.terms} redirects={data.redirects} />
    {#if data.users}
      <UserStats users={data.users} />
    {/if}
    {#if data.system}
      <SystemStats system={data.system} />
    {/if}
  {/if}
  {#each tiles as tile (tile.key)}
    {#await tile.load() then module}
      <module.default />
    {:catch}
      <!-- nothing: the overview stays usable without the tile -->
    {/await}
  {/each}
</div>
