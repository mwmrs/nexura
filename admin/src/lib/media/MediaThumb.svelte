<script lang="ts">
  import { t } from '../i18n';
  import { KIND_BADGES, kindOf, lookup, type Media } from './media';

  // A small preview of a medium by ID, e.g. in the block settings and for the featured image.

  let { id, size = 'h-16 w-16' }: { id: string; size?: string } = $props();

  let media = $state<Media | null | undefined>(undefined);

  $effect(() => {
    const current = id;
    media = undefined;
    void lookup(current).then((found) => {
      if (current === id) {
        media = found;
      }
    });
  });
</script>

<span class="flex shrink-0 items-center justify-center overflow-hidden rounded bg-gray-100 {size}">
  {#if media?.thumbnailUrl}
    <img
      src={media.thumbnailUrl}
      alt={media.alt ?? media.filename}
      width={media.width}
      height={media.height}
      class="h-full w-full object-cover"
    />
  {:else if media}
    <span class="text-xs font-semibold text-gray-600">{KIND_BADGES[kindOf(media)]}</span>
  {:else if media === null}
    <span class="p-1 text-center text-xs text-gray-600">{t('block.imageMissing')}</span>
  {/if}
</span>
