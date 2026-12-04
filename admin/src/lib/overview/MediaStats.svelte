<script lang="ts">
  import type { components } from '../api/schema';
  import { bytes, count } from '../format';
  import { t } from '../i18n';
  import type { MessageKey } from '../i18n/de';
  import { BASE } from '../router.svelte';
  import Tile from './Tile.svelte';

  type Counts = components['schemas']['MediaCounts'];

  let { media, admin }: { media: Counts; admin: boolean } = $props();

  const KINDS: { kind: 'image' | 'audio' | 'video' | 'pdf'; label: MessageKey }[] = [
    { kind: 'image', label: 'media.images' },
    { kind: 'audio', label: 'media.audios' },
    { kind: 'video', label: 'media.videos' },
    { kind: 'pdf', label: 'media.pdfs' },
  ];
</script>

<Tile id="tile-media" title={t('overview.media')}>
  <dl class="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-sm">
    {#each KINDS as { kind, label } (kind)}
      <dt><a class="hover:underline" href="{BASE}/media?kind={kind}">{t(label)}</a></dt>
      <dd class="text-right tabular-nums">{count(media[kind])}</dd>
    {/each}
    {#if media.bytes !== undefined}
      <dt class="text-gray-600">{t('overview.storage')}</dt>
      <dd class="text-right tabular-nums">{bytes(media.bytes)}</dd>
    {/if}
    {#if media.missingAlt !== undefined}
      <dt>
        <a class="hover:underline" href="{BASE}/media?kind=image&alt=missing"
          >{t('overview.missingAlt')}</a
        >
      </dt>
      <dd class="text-right tabular-nums" class:text-amber-700={media.missingAlt > 0}>
        {count(media.missingAlt)}
      </dd>
    {/if}
  </dl>
  {#if admin}
    <a class="text-primary mt-2 inline-block text-sm hover:underline" href="{BASE}/media/ai"
      >{t('overview.aiRun')}</a
    >
  {/if}
</Tile>
