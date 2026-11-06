<script lang="ts">
  import { t } from '../lib/i18n';
  import { pluginComponent } from '../lib/plugins/pages';
  import { session } from '../lib/session.svelte';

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

{#if tiles.length > 0}
  <div class="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
    {#each tiles as tile (tile.key)}
      {#await tile.load() then module}
        <module.default />
      {:catch}
        <!-- nothing: the overview stays usable without the tile -->
      {/await}
    {/each}
  </div>
{/if}
