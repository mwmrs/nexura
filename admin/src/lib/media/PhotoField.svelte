<script lang="ts">
  import { t } from '../i18n';
  import MediaPicker from './MediaPicker.svelte';
  import MediaThumb from './MediaThumb.svelte';

  // The author photo of a user (SPEC §5.1): a public image from the media library.

  let {
    value = $bindable(null),
    disabled = false,
    error = '',
    hint = '',
    onchange,
  }: {
    value?: string | null;
    disabled?: boolean;
    error?: string;
    hint?: string;
    /** Called after a photo was picked or removed. */
    onchange?: (value: string | null) => void;
  } = $props();

  let pickerOpen = $state(false);

  function change(next: string | null) {
    value = next;
    onchange?.(next);
  }
</script>

<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="photo-title">
  <h2 id="photo-title" class="mb-3 font-semibold">{t('photo.title')}</h2>
  {#if value}
    <MediaThumb id={value} size="aspect-square w-32" />
  {:else}
    <p class="text-sm text-gray-600">{t('photo.none')}</p>
  {/if}
  {#if error}
    <p class="mt-1 text-sm text-red-700">{t('photo.title')} {error}</p>
  {/if}
  {#if hint}
    <p class="mt-2 text-sm text-gray-600">{hint}</p>
  {/if}
  {#if !disabled}
    <div class="mt-2 flex gap-3">
      <button type="button" class="text-primary hover:underline" onclick={() => (pickerOpen = true)}
        >{t(value ? 'photo.change' : 'photo.choose')}</button
      >
      {#if value}
        <button type="button" class="text-red-700 hover:underline" onclick={() => change(null)}
          >{t('common.remove')}</button
        >
      {/if}
    </div>
  {/if}
</section>

<MediaPicker
  bind:open={pickerOpen}
  title={t('photo.pick')}
  kind="image"
  visibility="public"
  onpick={([media]) => {
    if (media) {
      change(media.id);
    }
  }}
/>
