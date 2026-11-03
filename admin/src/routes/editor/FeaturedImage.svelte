<script lang="ts">
  import { t } from '../../lib/i18n';
  import type { MediaVisibility } from '../../lib/media/media';
  import MediaPicker from '../../lib/media/MediaPicker.svelte';
  import MediaThumb from '../../lib/media/MediaThumb.svelte';

  // The featured image in the editor's sidebar (SPEC §15).

  let {
    value = $bindable(null),
    disabled,
    visibility,
    error = '',
  }: {
    value?: string | null;
    disabled: boolean;
    /** Visibility proposed for uploads. */
    visibility: MediaVisibility;
    error?: string;
  } = $props();

  let pickerOpen = $state(false);
</script>

<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="featured-title">
  <h2 id="featured-title" class="mb-3 font-semibold">{t('editor.featured')}</h2>
  {#if value}
    <MediaThumb id={value} size="aspect-video w-full" />
  {:else}
    <p class="text-sm text-gray-600">{t('editor.featuredNone')}</p>
  {/if}
  {#if error}
    <p class="mt-1 text-sm text-red-700">{t('editor.featured')} {error}</p>
  {/if}
  {#if !disabled}
    <div class="mt-2 flex gap-3">
      <button type="button" class="text-primary hover:underline" onclick={() => (pickerOpen = true)}
        >{t(value ? 'editor.featuredChange' : 'editor.featuredChoose')}</button
      >
      {#if value}
        <button type="button" class="text-red-700 hover:underline" onclick={() => (value = null)}
          >{t('common.remove')}</button
        >
      {/if}
    </div>
  {/if}
</section>

<MediaPicker
  bind:open={pickerOpen}
  title={t('media.pickImage')}
  kind="image"
  {visibility}
  onpick={([media]) => {
    if (media) {
      value = media.id;
    }
  }}
/>
