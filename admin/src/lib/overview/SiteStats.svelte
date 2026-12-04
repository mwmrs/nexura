<script lang="ts">
  import type { components } from '../api/schema';
  import { count } from '../format';
  import { t } from '../i18n';
  import { BASE } from '../router.svelte';
  import Tile from './Tile.svelte';

  let { terms, redirects }: { terms: components['schemas']['TermCounts']; redirects?: number } =
    $props();
</script>

<Tile id="tile-site" title={t('overview.terms')}>
  <dl class="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-sm">
    <dt><a class="hover:underline" href="{BASE}/categories">{t('nav.categories')}</a></dt>
    <dd class="text-right tabular-nums">{count(terms.categories)}</dd>
    <dt><a class="hover:underline" href="{BASE}/tags">{t('nav.tags')}</a></dt>
    <dd class="text-right tabular-nums">{count(terms.tags)}</dd>
    {#if redirects !== undefined}
      <dt><a class="hover:underline" href="{BASE}/redirects">{t('overview.redirects')}</a></dt>
      <dd class="text-right tabular-nums">{count(redirects)}</dd>
    {/if}
  </dl>
</Tile>
