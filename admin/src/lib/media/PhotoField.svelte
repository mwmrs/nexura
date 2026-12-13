<script lang="ts">
  import { t } from '../i18n';
  import type { MessageKey } from '../i18n/de';
  import MediaPicker from './MediaPicker.svelte';
  import MediaThumb from './MediaThumb.svelte';

  // A public image from the media library: the author photo of a user (SPEC §5.1) or, with
  // texts="siteIcon", the icon of the website (SPEC §15).

  let {
    value = $bindable(null),
    disabled = false,
    error = '',
    hint = '',
    texts = 'photo',
    onchange,
  }: {
    value?: string | null;
    disabled?: boolean;
    error?: string;
    hint?: string;
    /** Prefix of the messages title, none, choose, change and pick. */
    texts?: 'photo' | 'siteIcon';
    /** Called after a photo was picked or removed. */
    onchange?: (value: string | null) => void;
  } = $props();

  const text = (key: string) => t(`${texts}.${key}` as MessageKey);

  let pickerOpen = $state(false);

  function change(next: string | null) {
    value = next;
    onchange?.(next);
  }
</script>

<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="{texts}-title">
  <h2 id="{texts}-title" class="mb-3 font-semibold">{text('title')}</h2>
  {#if value}
    <MediaThumb id={value} size="aspect-square w-32" />
  {:else}
    <p class="text-sm text-gray-600">{text('none')}</p>
  {/if}
  {#if error}
    <p class="mt-1 text-sm text-red-700">{text('title')} {error}</p>
  {/if}
  {#if hint}
    <p class="mt-2 text-sm text-gray-600">{hint}</p>
  {/if}
  {#if !disabled}
    <div class="mt-2 flex gap-3">
      <button type="button" class="text-primary hover:underline" onclick={() => (pickerOpen = true)}
        >{text(value ? 'change' : 'choose')}</button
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
  title={text('pick')}
  kind="image"
  visibility="public"
  onpick={([media]) => {
    if (media) {
      change(media.id);
    }
  }}
/>
