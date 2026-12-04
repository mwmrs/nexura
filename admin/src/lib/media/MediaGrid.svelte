<script lang="ts">
  import { t } from '../i18n';
  import { KIND_BADGES, kindOf, type Media } from './media';

  // Media as tiles. With `selected` the tiles are toggle buttons (picker), otherwise they open
  // the medium (library).

  let {
    items,
    selected = null,
    onselect,
  }: {
    items: Media[];
    /** IDs of the chosen media, or null when tiles do not toggle. */
    selected?: ReadonlySet<string> | null;
    onselect: (media: Media) => void;
  } = $props();
</script>

{#if items.length === 0}
  <p class="rounded border border-gray-200 bg-white px-3 py-6 text-center text-gray-600">
    {t('media.empty')}
  </p>
{:else}
  <ul class="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-6">
    {#each items as item (item.id)}
      {@const chosen = selected?.has(item.id) ?? false}
      <li>
        <button
          type="button"
          class="block w-full overflow-hidden rounded border bg-white text-left hover:border-primary focus-visible:outline-2 focus-visible:outline-primary"
          class:border-gray-200={!chosen}
          class:border-primary={chosen}
          class:ring-2={chosen}
          class:ring-primary={chosen}
          aria-pressed={selected ? chosen : undefined}
          onclick={() => onselect(item)}
        >
          <span class="relative flex aspect-square items-center justify-center bg-gray-100">
            {#if item.thumbnailUrl}
              <img
                src={item.thumbnailUrl}
                alt=""
                width={item.width}
                height={item.height}
                loading="lazy"
                class="h-full w-full object-cover"
              />
            {:else}
              <span class="text-lg font-semibold text-gray-600" aria-hidden="true"
                >{KIND_BADGES[kindOf(item)]}</span
              >
            {/if}
            {#if item.altAi}
              <span
                class="absolute top-1 right-1 rounded bg-gray-900/80 px-1.5 py-0.5 text-xs text-white"
                title={t('media.altAi')}>{t('media.aiBadge')}</span
              >
            {/if}
            {#if item.visibility === 'protected'}
              <span
                class="absolute top-1 left-1 rounded bg-gray-900/80 px-1.5 py-0.5 text-xs text-white"
                >{t('media.protected')}</span
              >
            {/if}
          </span>
          <span class="block truncate px-2 py-1 text-sm">{item.filename}</span>
        </button>
      </li>
    {/each}
  </ul>
{/if}
