<script lang="ts">
  import type { Editor } from '@tiptap/core';
  import { t } from '../i18n';
  import type { MessageKey } from '../i18n/de';
  import { isAllowedUrl } from './urls';

  // The floating formatting bar for selected text (SPEC §15); mounted by RichText into the
  // element that Tiptap's bubble menu positions.

  let { view }: { view: { editor: Editor | null; tick: number } } = $props();

  type Mark =
    'bold' | 'italic' | 'underline' | 'strike' | 'code' | 'highlight' | 'subscript' | 'superscript';
  const MARKS: { mark: Mark; label: MessageKey; text: string; css: string }[] = [
    { mark: 'bold', label: 'mark.bold', text: 'B', css: 'font-bold' },
    { mark: 'italic', label: 'mark.italic', text: 'I', css: 'italic' },
    { mark: 'underline', label: 'mark.underline', text: 'U', css: 'underline' },
    { mark: 'strike', label: 'mark.strike', text: 'S', css: 'line-through' },
    { mark: 'code', label: 'mark.code', text: '</>', css: 'font-mono' },
    { mark: 'highlight', label: 'mark.highlight', text: 'H', css: 'bg-yellow-200' },
    { mark: 'subscript', label: 'mark.subscript', text: 'x₂', css: '' },
    { mark: 'superscript', label: 'mark.superscript', text: 'x²', css: '' },
  ];

  let linking = $state(false);
  let href = $state('');
  let newTab = $state(false);
  let invalid = $state(false);

  const editor = $derived(view.editor);

  function active(name: string): boolean {
    void view.tick;
    return editor?.isActive(name) ?? false;
  }

  function toggle(mark: Mark) {
    editor?.chain().focus().toggleMark(mark).run();
  }

  function openLink() {
    const attrs = editor?.getAttributes('link') ?? {};
    href = typeof attrs.href === 'string' ? attrs.href : '';
    newTab = attrs.target === '_blank';
    invalid = false;
    linking = true;
  }

  function applyLink(event: SubmitEvent) {
    event.preventDefault();
    const value = href.trim();
    if (value === '') {
      editor?.chain().extendMarkRange('link').unsetLink().run();
      done();
      return;
    }
    if (!isAllowedUrl(value)) {
      invalid = true;
      return;
    }
    editor
      ?.chain()
      .extendMarkRange('link')
      .setLink({ href: value, target: newTab ? '_blank' : null })
      .run();
    done();
  }

  // Back to the text only after the Enter that submitted the form, or it would replace the
  // selected text with a line break.
  function done() {
    linking = false;
    setTimeout(() => editor?.commands.focus(), 0);
  }
</script>

<div
  class="flex flex-wrap items-center gap-1 rounded border border-gray-300 bg-white p-1 shadow"
  role="toolbar"
  aria-label={t('editor.format')}
>
  {#if linking}
    <form class="flex flex-wrap items-center gap-2" onsubmit={applyLink}>
      <input
        aria-label={t('editor.linkUrl')}
        placeholder="https://"
        class="w-56 rounded border border-gray-300 px-2 py-0.5"
        aria-invalid={invalid}
        bind:value={href}
      />
      <label class="flex items-center gap-1 text-sm">
        <input type="checkbox" bind:checked={newTab} />
        {t('editor.linkNewTab')}
      </label>
      <button type="submit" class="rounded bg-primary px-2 py-0.5 text-white"
        >{t('common.save')}</button
      >
      <button type="button" class="px-2 py-0.5" onclick={() => (linking = false)}
        >{t('common.cancel')}</button
      >
      {#if invalid}
        <span class="text-sm text-red-700">{t('editor.linkInvalid')}</span>
      {/if}
    </form>
  {:else}
    {#each MARKS as item (item.mark)}
      <button
        type="button"
        class="min-w-8 rounded px-2 py-0.5 hover:bg-gray-100 {item.css}"
        class:bg-gray-200={active(item.mark)}
        aria-label={t(item.label)}
        aria-pressed={active(item.mark)}
        onclick={() => toggle(item.mark)}>{item.text}</button
      >
    {/each}
    <button
      type="button"
      class="rounded px-2 py-0.5 hover:bg-gray-100"
      class:bg-gray-200={active('link')}
      aria-pressed={active('link')}
      onclick={openLink}>{t('mark.link')}</button
    >
  {/if}
</div>
