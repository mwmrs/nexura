import type { Editor, JSONContent } from '@tiptap/core';
import type { Node as PmNode } from '@tiptap/pm/model';
import { NodeSelection, TextSelection } from '@tiptap/pm/state';
import type { MessageKey } from '../i18n/de';

/** What blocks need from the page around the editor. */
export interface BlockHost {
  /** Opens the media picker for images; `onpick` gets the chosen IDs in order. */
  pickImages(multiple: boolean, onpick: (ids: string[]) => void): void;
  /** Opens the media picker for one audio or video file. */
  pickPlayable(kind: 'audio' | 'video', onpick: (id: string) => void): void;
}

/** A block that the insert menu and the "/" menu offer. */
export interface BlockCommand {
  id: string;
  label: MessageKey;
  /** Extra search words for the "/" menu. */
  keywords: string;
  adminOnly?: boolean;
  run: (editor: Editor, host: BlockHost) => void;
}

/** The server's limit for images in a gallery (DocumentSchema). */
export const MAX_GALLERY = 50;

const paragraph = (): JSONContent => ({ type: 'paragraph' });
const column = (): JSONContent => ({ type: 'column', content: [paragraph()] });

/**
 * Inserts a block: it replaces the empty text block at the cursor, or follows the current one.
 * Blocks without text get selected, so that their settings open; others get the cursor.
 */
export function insertBlock(editor: Editor, node: JSONContent): void {
  const { selection } = editor.state;
  const { $from } = selection;
  // A selected block (e.g. the image just inserted) is followed, not preceded.
  const depth = Math.max($from.depth, 1);
  const selected = selection instanceof NodeSelection;
  const start = selected ? selection.to : $from.before(depth);
  const end = selected ? selection.to : $from.after(depth);
  const replace = !selected && $from.parent.isTextblock && $from.parent.content.size === 0;
  const inserted = editor
    .chain()
    .focus()
    .insertContentAt(replace ? { from: start, to: end } : end, node)
    .run();
  if (!inserted) {
    return;
  }
  const pos = replace ? start : end;
  const { state, view } = editor;
  const target = state.doc.nodeAt(pos);
  if (target?.isAtom) {
    view.dispatch(state.tr.setSelection(NodeSelection.create(state.doc, pos)));
  } else if (target) {
    view.dispatch(state.tr.setSelection(TextSelection.near(state.doc.resolve(pos + 1))));
  }
}

export const BLOCKS: BlockCommand[] = [
  {
    id: 'paragraph',
    label: 'block.paragraph',
    keywords: 'text absatz',
    run: (e) => e.chain().focus().setParagraph().run(),
  },
  ...([2, 3, 4] as const).map((level) => ({
    id: `heading${level}`,
    label: `block.heading${level}` as MessageKey,
    keywords: `h${level} überschrift titel`,
    run: (e: Editor) => e.chain().focus().setHeading({ level }).run(),
  })),
  {
    id: 'bulletList',
    label: 'block.bulletList',
    keywords: 'liste aufzählung ul',
    run: (e) => e.chain().focus().toggleBulletList().run(),
  },
  {
    id: 'orderedList',
    label: 'block.orderedList',
    keywords: 'liste nummeriert ol',
    run: (e) => e.chain().focus().toggleOrderedList().run(),
  },
  {
    id: 'blockquote',
    label: 'block.blockquote',
    keywords: 'zitat quote',
    run: (e) => e.chain().focus().toggleBlockquote().run(),
  },
  {
    id: 'codeBlock',
    label: 'block.codeBlock',
    keywords: 'code quelltext',
    run: (e) => e.chain().focus().toggleCodeBlock().run(),
  },
  {
    id: 'horizontalRule',
    label: 'block.horizontalRule',
    keywords: 'linie trenner hr',
    run: (e) => e.chain().focus().setHorizontalRule().run(),
  },
  {
    id: 'image',
    label: 'block.image',
    keywords: 'bild foto grafik medien',
    run: (e, host) =>
      host.pickImages(false, ([id]) => {
        if (id) {
          insertBlock(e, { type: 'image', attrs: { mediaId: id } });
        }
      }),
  },
  {
    id: 'gallery',
    label: 'block.gallery',
    keywords: 'galerie bilder fotos medien',
    run: (e, host) =>
      host.pickImages(true, (ids) => {
        if (ids.length > 0) {
          insertBlock(e, { type: 'gallery', attrs: { mediaIds: ids.slice(0, MAX_GALLERY) } });
        }
      }),
  },
  {
    id: 'audio',
    label: 'block.audio',
    keywords: 'ton podcast mp3 musik medien',
    run: (e, host) =>
      host.pickPlayable('audio', (id) => insertBlock(e, { type: 'audio', attrs: { mediaId: id } })),
  },
  {
    id: 'video',
    label: 'block.video',
    keywords: 'film mp4 medien',
    run: (e, host) =>
      host.pickPlayable('video', (id) => insertBlock(e, { type: 'video', attrs: { mediaId: id } })),
  },
  {
    id: 'table',
    label: 'block.table',
    keywords: 'tabelle',
    run: (e) => e.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run(),
  },
  {
    id: 'columns2',
    label: 'block.columns2',
    keywords: 'spalten zwei',
    run: (e) => insertBlock(e, { type: 'columns', content: [column(), column()] }),
  },
  {
    id: 'columns3',
    label: 'block.columns3',
    keywords: 'spalten drei',
    run: (e) => insertBlock(e, { type: 'columns', content: [column(), column(), column()] }),
  },
  {
    id: 'callout',
    label: 'block.callout',
    keywords: 'hinweis kasten info warnung',
    run: (e) =>
      insertBlock(e, { type: 'callout', attrs: { variant: 'info' }, content: [paragraph()] }),
  },
  {
    id: 'button',
    label: 'block.button',
    keywords: 'schaltfläche link knopf',
    run: (e) => insertBlock(e, { type: 'button', attrs: { text: '', url: '' } }),
  },
  {
    id: 'embed',
    label: 'block.embed',
    keywords: 'video youtube vimeo einbetten',
    run: (e) => insertBlock(e, { type: 'embed', attrs: { url: '' } }),
  },
  {
    id: 'html',
    label: 'block.html',
    keywords: 'html roh code',
    adminOnly: true,
    run: (e) => insertBlock(e, { type: 'html', attrs: { html: '' } }),
  },
];

export function blocksFor(admin: boolean, query = ''): BlockCommand[] {
  const words = query.toLowerCase().trim();
  return BLOCKS.filter(
    (block) =>
      (admin || !block.adminOnly) &&
      (words === '' || `${block.id} ${block.keywords}`.toLowerCase().includes(words)),
  );
}

/** Blocks with settings in BlockSettings. */
const SETTINGS = new Set([
  'heading',
  'codeBlock',
  'image',
  'gallery',
  'audio',
  'video',
  'embed',
  'table',
  'columns',
  'callout',
  'button',
  'html',
]);

export interface SelectedBlock {
  node: PmNode;
  pos: number;
}

/** The selected block, or the innermost block with settings around the cursor. */
export function selectedBlock(editor: Editor): SelectedBlock | null {
  const { selection } = editor.state;
  if (selection instanceof NodeSelection && SETTINGS.has(selection.node.type.name)) {
    return { node: selection.node, pos: selection.from };
  }
  const { $from } = selection;
  for (let depth = $from.depth; depth > 0; depth--) {
    const node = $from.node(depth);
    if (SETTINGS.has(node.type.name)) {
      return { node, pos: $from.before(depth) };
    }
  }
  return null;
}

/** Sets attributes of the block at `pos` without moving the focus out of the settings field. */
export function setAttrs(
  editor: Editor,
  block: SelectedBlock,
  attrs: Record<string, unknown>,
): void {
  const { state, view } = editor;
  const node = state.doc.nodeAt(block.pos);
  if (node?.type === block.node.type) {
    view.dispatch(state.tr.setNodeMarkup(block.pos, undefined, { ...node.attrs, ...attrs }));
  }
}

/** Moves the top-level block at the cursor one place up or down (keyboard alternative to dragging). */
export function moveBlock(editor: Editor, direction: -1 | 1): boolean {
  const { state, view } = editor;
  const { selection } = state;
  const $pos = selection.$from;
  const index = $pos.index(0);
  const other = index + direction;
  if (other < 0 || other >= state.doc.childCount) {
    return false;
  }
  const node = state.doc.child(index);
  let start = 0;
  for (let i = 0; i < index; i++) {
    start += state.doc.child(i).nodeSize;
  }
  const tr = state.tr.delete(start, start + node.nodeSize);
  const target =
    direction === -1
      ? start - state.doc.child(other).nodeSize
      : start + state.doc.child(other).nodeSize;
  tr.insert(target, node);
  const offset = selection.from - start;
  const mapped = Math.min(target + offset, tr.doc.content.size);
  tr.setSelection(
    selection instanceof NodeSelection
      ? NodeSelection.create(tr.doc, target)
      : TextSelection.near(tr.doc.resolve(mapped)),
  );
  view.dispatch(tr.scrollIntoView());
  return true;
}
