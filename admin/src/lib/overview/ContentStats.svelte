<script lang="ts">
  import type { components } from '../api/schema';
  import { count } from '../format';
  import { t } from '../i18n';
  import type { MessageKey } from '../i18n/de';
  import { BASE } from '../router.svelte';
  import Tile from './Tile.svelte';

  type Counts = components['schemas']['ContentCounts'];

  let { posts, pages }: { posts: Counts; pages: Counts } = $props();

  const STATUSES = ['published', 'scheduled', 'pending', 'draft', 'trash'] as const;
  const rows = $derived([
    { label: 'content.posts' as MessageKey, path: '/posts', counts: posts },
    { label: 'content.pages' as MessageKey, path: '/pages', counts: pages },
  ]);
</script>

<Tile id="tile-content" title={t('overview.content')}>
  <table class="w-full text-sm">
    <thead>
      <tr class="text-left text-gray-600">
        <th scope="col" class="py-1 font-normal"><span class="sr-only">{t('media.kind')}</span></th>
        {#each STATUSES as status (status)}
          <th scope="col" class="px-1 py-1 text-right font-normal">{t(`status.${status}`)}</th>
        {/each}
      </tr>
    </thead>
    <tbody>
      {#each rows as row (row.path)}
        <tr class="border-t border-gray-100">
          <th scope="row" class="py-1 text-left font-medium">
            <a class="text-primary hover:underline" href={BASE + row.path}>{t(row.label)}</a>
          </th>
          {#each STATUSES as status (status)}
            <td class="px-1 py-1 text-right tabular-nums">
              {#if row.counts[status] > 0}
                <a class="hover:underline" href="{BASE}{row.path}?status={status}"
                  >{count(row.counts[status])}</a
                >
              {:else}
                <span class="text-gray-400">0</span>
              {/if}
            </td>
          {/each}
        </tr>
      {/each}
    </tbody>
  </table>
</Tile>
