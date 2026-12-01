<script lang="ts">
  import type { Editor } from '@tiptap/core';
  import { t } from '../i18n';
  import type { MessageKey } from '../i18n/de';
  import MediaThumb from '../media/MediaThumb.svelte';
  import { MAX_GALLERY, setAttrs, type BlockHost, type SelectedBlock } from './blocks';
  import { ALIGNS, BUTTON_VARIANTS, CALLOUT_VARIANTS } from './schema';
  import { isAllowedUrl, isEmbedUrl } from './urls';

  // Settings of the block at the cursor: attributes that have no place in the text (SPEC §7.1).

  let {
    editor,
    block,
    admin,
    editable,
    host,
  }: {
    editor: Editor;
    block: SelectedBlock;
    admin: boolean;
    editable: boolean;
    host: BlockHost;
  } = $props();

  const attrs = $derived(block.node.attrs as Record<string, unknown>);
  const type = $derived(block.node.type.name);
  const LABELS: Record<string, MessageKey> = {
    heading: 'block.heading',
    codeBlock: 'block.codeBlock',
    image: 'block.image',
    gallery: 'block.gallery',
    audio: 'block.audio',
    video: 'block.video',
    embed: 'block.embed',
    table: 'block.table',
    columns: 'block.columns',
    callout: 'block.callout',
    button: 'block.button',
    html: 'block.html',
  };

  function text(name: string): string {
    const value = attrs[name];
    return typeof value === 'string' ? value : '';
  }

  function set(name: string, value: unknown) {
    setAttrs(editor, block, { [name]: value === '' ? null : value });
  }

  function onInput(name: string) {
    return (event: Event) => set(name, (event.currentTarget as HTMLInputElement).value);
  }

  // Embed height in pixels (charts): empty or out of range removes it, as the server would reject it.
  function onHeight(event: Event) {
    const value = Number.parseInt((event.currentTarget as HTMLInputElement).value, 10);
    set('height', Number.isInteger(value) && value >= 50 && value <= 3000 ? value : null);
  }

  // Columns: add or remove the last column (2 to 3).
  function setColumns(count: number) {
    const node = editor.state.doc.nodeAt(block.pos);
    if (!node || node.type.name !== 'columns' || count === node.childCount) {
      return;
    }
    const { tr, schema } = editor.state;
    if (count > node.childCount) {
      const column = schema.nodes.column!.create(null, schema.nodes.paragraph!.create());
      tr.insert(block.pos + node.nodeSize - 1, column);
    } else {
      const last = node.lastChild!;
      const end = block.pos + node.nodeSize - 1;
      tr.delete(end - last.nodeSize, end);
    }
    editor.view.dispatch(tr);
  }

  const mediaIds = $derived(
    Array.isArray(attrs.mediaIds) ? attrs.mediaIds.filter((v) => typeof v === 'string') : [],
  );

  function moveImage(index: number, direction: -1 | 1) {
    const ids = [...mediaIds];
    [ids[index], ids[index + direction]] = [ids[index + direction]!, ids[index]!];
    set('mediaIds', ids);
  }

  function addImages(added: string[]) {
    const ids = [...mediaIds, ...added.filter((other) => !mediaIds.includes(other))];
    set('mediaIds', ids.slice(0, MAX_GALLERY));
  }

  const id = $props.id();
</script>

<section class="rounded border border-gray-200 bg-white p-3" aria-labelledby="{id}-title">
  <h2 id="{id}-title" class="mb-2 font-semibold">
    {t('editor.blockSettings', { block: t(LABELS[type] ?? 'block.paragraph') })}
  </h2>
  <fieldset class="flex flex-wrap items-end gap-3" disabled={!editable}>
    {#if type === 'heading'}
      <label class="flex flex-col text-sm">
        {t('block.level')}
        <select
          class="rounded border border-gray-300 px-2 py-1"
          value={String(attrs.level)}
          onchange={(event) => set('level', Number(event.currentTarget.value))}
        >
          {#each [2, 3, 4, 5, 6] as level (level)}
            <option value={String(level)}>H{level}</option>
          {/each}
        </select>
      </label>
    {:else if type === 'codeBlock'}
      <label class="flex flex-col text-sm">
        {t('block.language')}
        <input
          class="w-40 rounded border border-gray-300 px-2 py-1"
          placeholder="java"
          value={text('language')}
          oninput={onInput('language')}
        />
      </label>
    {:else if type === 'image' || type === 'gallery'}
      {#if type === 'image'}
        {#if text('mediaId')}
          <MediaThumb id={text('mediaId')} />
        {/if}
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1 text-sm"
          onclick={() => host.pickImages(false, ([chosen]) => chosen && set('mediaId', chosen))}
          >{t('block.replaceImage')}</button
        >
        <label class="flex flex-col text-sm">
          {t('block.alt')}
          <input
            class="w-56 rounded border border-gray-300 px-2 py-1"
            value={text('alt')}
            oninput={onInput('alt')}
          />
        </label>
        <label class="flex flex-col text-sm">
          {t('block.caption')}
          <input
            class="w-56 rounded border border-gray-300 px-2 py-1"
            value={text('caption')}
            oninput={onInput('caption')}
          />
        </label>
      {:else}
        <div class="w-full">
          <p class="mb-1 text-sm">{t('block.galleryImages')}</p>
          <ol class="flex flex-wrap gap-3">
            {#each mediaIds as mediaId, i (i)}
              <li class="flex flex-col items-center gap-1">
                <MediaThumb id={mediaId} />
                <span class="flex gap-1 text-sm">
                  <button
                    type="button"
                    class="rounded px-1 hover:bg-gray-100 disabled:opacity-40"
                    aria-label={t('block.imageUp', { n: String(i + 1) })}
                    disabled={i === 0}
                    onclick={() => moveImage(i, -1)}>←</button
                  >
                  <button
                    type="button"
                    class="rounded px-1 hover:bg-gray-100 disabled:opacity-40"
                    aria-label={t('block.imageDown', { n: String(i + 1) })}
                    disabled={i === mediaIds.length - 1}
                    onclick={() => moveImage(i, 1)}>→</button
                  >
                  <button
                    type="button"
                    class="rounded px-1 text-red-700 hover:bg-red-50 disabled:opacity-40"
                    aria-label={t('block.imageRemove', { n: String(i + 1) })}
                    disabled={mediaIds.length <= 1}
                    onclick={() =>
                      set(
                        'mediaIds',
                        mediaIds.filter((_, j) => j !== i),
                      )}>×</button
                  >
                </span>
              </li>
            {/each}
          </ol>
        </div>
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1 text-sm disabled:opacity-40"
          disabled={mediaIds.length >= MAX_GALLERY}
          onclick={() => host.pickImages(true, addImages)}>{t('block.addImages')}</button
        >
        <label class="flex flex-col text-sm">
          {t('block.galleryColumns')}
          <select
            class="rounded border border-gray-300 px-2 py-1"
            value={attrs.columns == null ? '' : String(attrs.columns)}
            onchange={(event) =>
              set(
                'columns',
                event.currentTarget.value === '' ? null : Number(event.currentTarget.value),
              )}
          >
            <option value="">{t('block.default')}</option>
            {#each [2, 3, 4] as count (count)}
              <option value={String(count)}>{count}</option>
            {/each}
          </select>
        </label>
      {/if}
    {:else if type === 'audio' || type === 'video'}
      {#if text('mediaId')}
        <MediaThumb id={text('mediaId')} />
      {/if}
      <button
        type="button"
        class="rounded border border-gray-300 px-2 py-1 text-sm"
        onclick={() => host.pickPlayable(type as 'audio' | 'video', (id) => set('mediaId', id))}
        >{t('block.replaceFile')}</button
      >
      <label class="flex flex-col text-sm">
        {t('block.mediaCaption')}
        <input
          class="w-56 rounded border border-gray-300 px-2 py-1"
          value={text('caption')}
          oninput={onInput('caption')}
        />
      </label>
    {:else if type === 'embed'}
      <label class="flex flex-col text-sm">
        {t('block.videoUrl')}
        <input
          class="w-72 rounded border border-gray-300 px-2 py-1"
          placeholder="https://www.youtube.com/watch?v=…"
          aria-invalid={!isEmbedUrl(text('url'))}
          value={text('url')}
          oninput={onInput('url')}
        />
      </label>
      <label class="flex flex-col text-sm">
        {t('block.caption')}
        <input
          class="w-56 rounded border border-gray-300 px-2 py-1"
          value={text('caption')}
          oninput={onInput('caption')}
        />
      </label>
      <label class="flex flex-col text-sm">
        {t('block.embedHeight')}
        <input
          class="w-24 rounded border border-gray-300 px-2 py-1"
          type="number"
          min="50"
          max="3000"
          step="1"
          value={typeof attrs.height === 'number' ? String(attrs.height) : ''}
          oninput={onHeight}
        />
      </label>
    {:else if type === 'callout'}
      <label class="flex flex-col text-sm">
        {t('block.variant')}
        <select
          class="rounded border border-gray-300 px-2 py-1"
          value={text('variant')}
          onchange={(event) => set('variant', event.currentTarget.value)}
        >
          {#each CALLOUT_VARIANTS as variant (variant)}
            <option value={variant}>{t(`callout.${variant}`)}</option>
          {/each}
        </select>
      </label>
    {:else if type === 'button'}
      <label class="flex flex-col text-sm">
        {t('block.buttonText')}
        <input
          class="w-48 rounded border border-gray-300 px-2 py-1"
          aria-invalid={text('text').trim() === ''}
          value={text('text')}
          oninput={onInput('text')}
        />
      </label>
      <label class="flex flex-col text-sm">
        {t('block.buttonUrl')}
        <input
          class="w-64 rounded border border-gray-300 px-2 py-1"
          placeholder="https:// oder /pfad"
          aria-invalid={!isAllowedUrl(text('url'))}
          value={text('url')}
          oninput={onInput('url')}
        />
      </label>
      <label class="flex flex-col text-sm">
        {t('block.variant')}
        <select
          class="rounded border border-gray-300 px-2 py-1"
          value={text('variant') || 'primary'}
          onchange={(event) => set('variant', event.currentTarget.value)}
        >
          {#each BUTTON_VARIANTS as variant (variant)}
            <option value={variant}>{t(`button.${variant}`)}</option>
          {/each}
        </select>
      </label>
    {:else if type === 'html'}
      {#if admin}
        <label class="flex w-full flex-col text-sm">
          {t('block.html')}
          <textarea
            class="h-40 w-full rounded border border-gray-300 px-2 py-1 font-mono"
            value={text('html')}
            oninput={onInput('html')}></textarea>
        </label>
        <p class="text-sm text-gray-600">{t('block.htmlHint')}</p>
      {:else}
        <p class="text-sm text-gray-600">{t('block.htmlAdminOnly')}</p>
      {/if}
    {:else if type === 'table'}
      <div class="flex flex-wrap gap-2 text-sm">
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1"
          onclick={() => editor.chain().focus().addRowAfter().run()}>{t('table.addRow')}</button
        >
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1"
          onclick={() => editor.chain().focus().addColumnAfter().run()}
          >{t('table.addColumn')}</button
        >
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1"
          onclick={() => editor.chain().focus().deleteRow().run()}>{t('table.deleteRow')}</button
        >
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1"
          onclick={() => editor.chain().focus().deleteColumn().run()}
          >{t('table.deleteColumn')}</button
        >
        <button
          type="button"
          class="rounded border border-gray-300 px-2 py-1"
          onclick={() => editor.chain().focus().toggleHeaderRow().run()}
          >{t('table.headerRow')}</button
        >
        <button
          type="button"
          class="rounded border border-red-300 px-2 py-1 text-red-700"
          onclick={() => editor.chain().focus().deleteTable().run()}>{t('table.delete')}</button
        >
      </div>
    {:else if type === 'columns'}
      <label class="flex flex-col text-sm">
        {t('block.columnCount')}
        <select
          class="rounded border border-gray-300 px-2 py-1"
          value={String(block.node.childCount)}
          onchange={(event) => setColumns(Number(event.currentTarget.value))}
        >
          <option value="2">2</option>
          <option value="3">3</option>
        </select>
      </label>
    {/if}

    {#if ['image', 'gallery', 'video', 'embed', 'table', 'columns'].includes(type)}
      <label class="flex flex-col text-sm">
        {t('block.align')}
        <select
          class="rounded border border-gray-300 px-2 py-1"
          value={text('align') || 'content'}
          onchange={(event) =>
            set(
              'align',
              event.currentTarget.value === 'content' ? null : event.currentTarget.value,
            )}
        >
          {#each ALIGNS as align (align)}
            <option value={align}>{t(`align.${align}`)}</option>
          {/each}
        </select>
      </label>
    {/if}
  </fieldset>
</section>
