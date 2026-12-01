<script lang="ts">
  import { Editor, type JSONContent } from '@tiptap/core';
  import BubbleMenu from '@tiptap/extension-bubble-menu';
  import { NodeSelection } from '@tiptap/pm/state';
  import { DropdownMenu } from 'bits-ui';
  import { mount, onMount, unmount } from 'svelte';
  import { t } from '../i18n';
  import type { MediaVisibility } from '../media/media';
  import MediaPicker from '../media/MediaPicker.svelte';
  import BlockSettings from './BlockSettings.svelte';
  import { blocksFor, moveBlock, selectedBlock, type BlockHost } from './blocks';
  import { clean, EMPTY_DOC } from './document';
  import { DragHandle } from './dragHandle';
  import { extensions } from './schema';
  import { SlashState, slashCommands } from './slash.svelte';
  import Toolbar from './Toolbar.svelte';

  // The Tiptap editor (SPEC §15): insert menu and "/" commands, floating formatting bar,
  // drag handle and the settings of the block at the cursor. Tiptap's core runs without its
  // own CSS (injectCSS: false); the styles are in app.css.

  let {
    content,
    editable,
    admin,
    label,
    uploadVisibility = 'protected',
    onchange,
    onready,
  }: {
    /** The initial document; RichText is recreated (`{#key}`) to load another one. */
    content: JSONContent | null;
    editable: boolean;
    admin: boolean;
    label: string;
    /** Visibility proposed for images uploaded from here (SPEC §11). */
    uploadVisibility?: MediaVisibility;
    onchange: (doc: JSONContent) => void;
    /** The editor's form of `content` once it is loaded; it may differ in detail from the input. */
    onready: (doc: JSONContent) => void;
  } = $props();

  let element: HTMLDivElement;
  // Shared with the formatting bar, which is mounted outside this component's markup.
  const view = $state<{ editor: Editor | null; tick: number }>({ editor: null, tick: 0 });
  const slash = new SlashState();
  // The open media picker and what to do with its choice.
  let picker = $state<{
    kind: 'image' | 'audio' | 'video';
    multiple: boolean;
    onpick: (ids: string[]) => void;
  } | null>(null);
  let pickerOpen = $state(false);
  const host: BlockHost = {
    pickImages(multiple, onpick) {
      picker = { kind: 'image', multiple, onpick };
      pickerOpen = true;
    },
    pickPlayable(kind, onpick) {
      picker = { kind, multiple: false, onpick: ([id]) => id && onpick(id) };
      pickerOpen = true;
    },
  };
  const blocks = $derived(blocksFor(admin));
  const block = $derived.by(() => {
    void view.tick;
    return view.editor ? selectedBlock(view.editor) : null;
  });

  onMount(() => {
    // Tiptap's bubble menu moves its element in and out of the DOM, so it gets one of its own.
    const bubble = document.createElement('div');
    // Measured before Tiptap sets max-content; as a full-width block it would be pushed aside.
    bubble.className = 'z-30 w-max';
    const toolbar = mount(Toolbar, { target: bubble, props: { view } });
    const editor = new Editor({
      element,
      extensions: [
        ...extensions(),
        BubbleMenu.configure({
          element: bubble,
          // Fixed in the body: inside the editor's scroll and padding boxes the offsets were off.
          appendTo: () => document.body,
          options: { strategy: 'fixed', placement: 'top', offset: 8, flip: true, shift: true },
          // Selected text only: blocks have their settings, code has no marks.
          shouldShow: ({ editor: e, state, from, to }) =>
            from !== to &&
            e.isEditable &&
            !(state.selection instanceof NodeSelection) &&
            !e.isActive('codeBlock'),
        }),
        slashCommands(slash, admin, host),
        DragHandle.configure({ label: t('editor.dragHandle') }),
      ],
      content: content ?? EMPTY_DOC,
      editable,
      injectCSS: false,
      editorProps: {
        attributes: {
          class: 'nx-editor-content',
          role: 'textbox',
          'aria-multiline': 'true',
          'aria-label': label,
        },
      },
      onTransaction: () => view.tick++,
      onUpdate: ({ editor: e }) => onchange(clean(e.getJSON())),
    });
    view.editor = editor;
    onready(clean(editor.getJSON()));
    return () => {
      view.editor = null;
      editor.destroy();
      void unmount(toolbar);
    };
  });

  $effect(() => {
    view.editor?.setEditable(editable);
  });

  function can(command: 'undo' | 'redo'): boolean {
    void view.tick;
    return view.editor?.can()[command]() ?? false;
  }
</script>

<div class="nx-editor rounded border border-gray-200 bg-white">
  {#if editable}
    <div
      class="sticky top-0 z-10 flex flex-wrap items-center gap-1 border-b border-gray-200 bg-white p-2"
      role="toolbar"
      aria-label={t('editor.toolbar')}
    >
      <DropdownMenu.Root>
        <DropdownMenu.Trigger class="rounded border border-gray-300 px-3 py-1 hover:bg-gray-100"
          >{t('editor.insert')}</DropdownMenu.Trigger
        >
        <DropdownMenu.Portal>
          <DropdownMenu.Content
            class="z-50 max-h-80 min-w-48 overflow-y-auto rounded border border-gray-200 bg-white p-1 shadow"
          >
            {#each blocks as item (item.id)}
              <DropdownMenu.Item
                class="cursor-pointer rounded px-3 py-1.5 data-highlighted:bg-gray-100"
                onSelect={() => view.editor && item.run(view.editor, host)}
                >{t(item.label)}</DropdownMenu.Item
              >
            {/each}
          </DropdownMenu.Content>
        </DropdownMenu.Portal>
      </DropdownMenu.Root>
      <button
        type="button"
        class="rounded px-2 py-1 hover:bg-gray-100 disabled:opacity-40"
        disabled={!can('undo')}
        onclick={() => view.editor?.chain().focus().undo().run()}>{t('editor.undo')}</button
      >
      <button
        type="button"
        class="rounded px-2 py-1 hover:bg-gray-100 disabled:opacity-40"
        disabled={!can('redo')}
        onclick={() => view.editor?.chain().focus().redo().run()}>{t('editor.redo')}</button
      >
      <button
        type="button"
        class="rounded px-2 py-1 hover:bg-gray-100"
        onclick={() => view.editor && moveBlock(view.editor, -1)}>{t('editor.moveUp')}</button
      >
      <button
        type="button"
        class="rounded px-2 py-1 hover:bg-gray-100"
        onclick={() => view.editor && moveBlock(view.editor, 1)}>{t('editor.moveDown')}</button
      >
      <span class="ml-auto text-sm text-gray-600">{t('editor.slashHint')}</span>
    </div>
  {/if}

  {#if block && view.editor}
    <div class="border-b border-gray-200 p-2">
      <BlockSettings editor={view.editor} {block} {admin} {editable} {host} />
    </div>
  {/if}

  <div class="relative px-10 py-4" bind:this={element}></div>
</div>

{#if picker}
  <MediaPicker
    bind:open={pickerOpen}
    title={t(
      picker.kind === 'audio'
        ? 'media.pickAudio'
        : picker.kind === 'video'
          ? 'media.pickVideo'
          : picker.multiple
            ? 'media.pickImages'
            : 'media.pickImage',
    )}
    multiple={picker.multiple}
    kind={picker.kind}
    visibility={uploadVisibility}
    onpick={(media) => picker?.onpick(media.map((item) => item.id))}
  />
{/if}

{#if slash.open && slash.rect}
  <ul
    role="listbox"
    aria-label={t('editor.insert')}
    class="fixed z-50 max-h-72 w-56 overflow-y-auto rounded border border-gray-200 bg-white p-1 shadow"
    style:left="{slash.rect.left}px"
    style:top="{slash.rect.bottom + 4}px"
  >
    {#each slash.items as item, i (item.id)}
      <li role="option" aria-selected={i === slash.active}>
        <button
          type="button"
          tabindex="-1"
          class="block w-full rounded px-3 py-1.5 text-left hover:bg-gray-100"
          class:bg-gray-100={i === slash.active}
          onmousedown={(event) => {
            event.preventDefault();
            slash.choose(item);
          }}>{t(item.label)}</button
        >
      </li>
    {:else}
      <li class="px-3 py-1.5 text-gray-600">{t('editor.noBlock')}</li>
    {/each}
  </ul>
{/if}
