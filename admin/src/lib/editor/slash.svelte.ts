import { Extension, type Editor, type Range } from '@tiptap/core';
import { PluginKey } from '@tiptap/pm/state';
import Suggestion from '@tiptap/suggestion';
import { blocksFor, type BlockCommand, type BlockHost } from './blocks';

/** What the "/" menu shows; SlashMenu renders it. */
export class SlashState {
  items = $state.raw<BlockCommand[]>([]);
  active = $state(0);
  open = $state(false);
  /** Where the menu opens: the bounding box of the "/" text. */
  rect = $state.raw<DOMRect | null>(null);
  #command: ((item: BlockCommand) => void) | null = null;

  choose(item: BlockCommand | undefined): void {
    if (item) {
      this.#command?.(item);
    }
  }

  update(props: {
    items: BlockCommand[];
    command: (item: BlockCommand) => void;
    clientRect?: (() => DOMRect | null) | null;
  }): void {
    this.items = props.items;
    this.#command = props.command;
    this.rect = props.clientRect?.() ?? null;
    this.active = Math.min(this.active, Math.max(props.items.length - 1, 0));
    this.open = true;
  }

  close(): void {
    this.open = false;
    this.active = 0;
  }

  /** Arrow keys and Enter while the menu is open; true if the key was used. */
  key(event: KeyboardEvent): boolean {
    if (!this.open || this.items.length === 0) {
      return false;
    }
    switch (event.key) {
      case 'ArrowDown':
        this.active = (this.active + 1) % this.items.length;
        return true;
      case 'ArrowUp':
        this.active = (this.active - 1 + this.items.length) % this.items.length;
        return true;
      case 'Enter':
        this.choose(this.items[this.active]);
        return true;
      case 'Escape':
        this.close();
        return true;
      default:
        return false;
    }
  }
}

/** "/" at the start of a word opens the block menu (SPEC §15). */
export function slashCommands(state: SlashState, admin: boolean, host: BlockHost) {
  return Extension.create({
    name: 'slashCommands',
    addProseMirrorPlugins() {
      return [
        Suggestion<BlockCommand, BlockCommand>({
          editor: this.editor,
          pluginKey: new PluginKey('slashCommands'),
          char: '/',
          // Only in plain text, not in code.
          allow: ({ state: editorState, range }) =>
            editorState.doc.resolve(range.from).parent.type.name !== 'codeBlock',
          items: ({ query }) => blocksFor(admin, query),
          command: ({
            editor,
            range,
            props,
          }: {
            editor: Editor;
            range: Range;
            props: BlockCommand;
          }) => {
            editor.chain().focus().deleteRange(range).run();
            props.run(editor, host);
          },
          render: () => ({
            onStart: (props) => state.update(props),
            onUpdate: (props) => state.update(props),
            onKeyDown: ({ event }) => state.key(event),
            onExit: () => state.close(),
          }),
        }),
      ];
    },
  });
}
