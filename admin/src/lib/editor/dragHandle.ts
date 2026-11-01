import { Extension } from '@tiptap/core';
import { NodeSelection, Plugin, PluginKey } from '@tiptap/pm/state';
import type { EditorView } from '@tiptap/pm/view';

// A handle beside the top-level block under the mouse; dragging it moves the block. Tiptap's
// drag handle extension needs the collaboration packages (Yjs), so this small plugin does the
// same with ProseMirror's own drag and drop. Positions go through CSSOM (CSP).

class HandleView {
  readonly handle: HTMLElement;
  #pos: number | null = null;

  constructor(
    private readonly view: EditorView,
    label: string,
  ) {
    this.handle = document.createElement('div');
    this.handle.className = 'nx-ed-handle';
    this.handle.draggable = true;
    this.handle.title = label;
    this.handle.setAttribute('aria-hidden', 'true');
    this.handle.textContent = '⠿';
    this.handle.hidden = true;
    this.handle.addEventListener('dragstart', this.dragStart);
    this.handle.addEventListener('dragend', () => (this.handle.hidden = true));
    view.dom.parentElement?.appendChild(this.handle);
  }

  /** Shows the handle at the top-level block at the given point. */
  show(event: MouseEvent): void {
    if (!this.view.editable) {
      this.handle.hidden = true;
      return;
    }
    const found = this.view.posAtCoords({ left: event.clientX, top: event.clientY });
    if (!found) {
      return;
    }
    const $pos = this.view.state.doc.resolve(found.pos);
    const pos = $pos.depth > 0 ? $pos.before(1) : found.inside >= 0 ? found.inside : null;
    const dom = pos === null ? null : this.view.nodeDOM(pos);
    if (pos === null || !(dom instanceof HTMLElement)) {
      return;
    }
    this.#pos = pos;
    this.handle.hidden = false;
    this.handle.style.top = `${dom.offsetTop}px`;
  }

  hide(): void {
    this.handle.hidden = true;
  }

  private readonly dragStart = (event: DragEvent): void => {
    const pos = this.#pos;
    if (pos === null || !event.dataTransfer) {
      return;
    }
    const { state } = this.view;
    const selection = NodeSelection.create(state.doc, pos);
    this.view.dispatch(state.tr.setSelection(selection));
    const slice = selection.content();
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData('text/plain', '');
    const dom = this.view.nodeDOM(pos);
    if (dom instanceof HTMLElement) {
      event.dataTransfer.setDragImage(dom, 0, 0);
    }
    // ProseMirror's drop handler inserts the slice and deletes the selection (move).
    this.view.dragging = { slice, move: true };
  };

  destroy(): void {
    this.handle.remove();
  }
}

export const DragHandle = Extension.create<{ label: string }>({
  name: 'dragHandle',

  addOptions() {
    return { label: '' };
  },

  addProseMirrorPlugins() {
    let handle: HandleView | null = null;
    return [
      new Plugin({
        key: new PluginKey('dragHandle'),
        view: (view) => {
          handle = new HandleView(view, this.options.label);
          return { destroy: () => handle?.destroy() };
        },
        props: {
          handleDOMEvents: {
            mousemove: (_view, event) => {
              handle?.show(event);
              return false;
            },
            keydown: () => {
              handle?.hide();
              return false;
            },
          },
        },
      }),
    ];
  },
});
