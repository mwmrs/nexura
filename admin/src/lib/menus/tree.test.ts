import { describe, expect, it } from 'vitest';
import {
  canIndent,
  canMoveDown,
  canMoveUp,
  canOutdent,
  count,
  fieldPath,
  fromDetail,
  indent,
  moveDown,
  moveUp,
  outdent,
  remove,
  toInput,
  type EditItem,
} from './tree';

function item(label: string, children: EditItem[] = []): EditItem {
  return {
    key: 0,
    label,
    targetType: 'url',
    url: '/',
    openInNewTab: false,
    target: null,
    children,
  };
}

/** The labels as a nested list, to compare shapes. */
function shape(items: EditItem[]): unknown[] {
  return items.map((i) => (i.children.length ? [i.label, shape(i.children)] : i.label));
}

describe('menu tree', () => {
  const tree = [item('a', [item('a1'), item('a2')]), item('b'), item('c')];

  it('moves items within their level', () => {
    expect(shape(moveUp(tree, [1]))).toEqual(['b', ['a', ['a1', 'a2']], 'c']);
    expect(shape(moveDown(tree, [0, 0]))).toEqual([['a', ['a2', 'a1']], 'b', 'c']);
    expect(canMoveUp([0])).toBe(false);
    expect(canMoveDown(tree, [2])).toBe(false);
    expect(moveDown(tree, [2])).toBe(tree);
  });

  it('indents under the previous sibling and outdents after the parent', () => {
    expect(shape(indent(tree, [1]))).toEqual([['a', ['a1', 'a2', 'b']], 'c']);
    expect(canIndent(tree, [0])).toBe(false);
    expect(shape(outdent(tree, [0, 0]))).toEqual([['a', ['a2']], 'a1', 'b', 'c']);
    expect(canOutdent([0])).toBe(false);
  });

  it('keeps the original tree unchanged', () => {
    indent(tree, [1]);
    remove(tree, [0, 1]);
    expect(shape(tree)).toEqual([['a', ['a1', 'a2']], 'b', 'c']);
    expect(shape(remove(tree, [0, 1]))).toEqual([['a', ['a1']], 'b', 'c']);
  });

  it('does not indent beyond four levels, counting the children', () => {
    const deep = [item('1', [item('2', [item('3a', [item('4')]), item('3b', [item('4b')])])])];
    // "3b" with its child would reach level 5.
    expect(canIndent(deep, [0, 0, 1])).toBe(false);
    const flat = [item('1', [item('2', [item('3a'), item('3b')])])];
    expect(canIndent(flat, [0, 0, 1])).toBe(true);
  });

  it('names fields like the server and converts for saving', () => {
    expect(fieldPath([2, 0, 1])).toBe('items[2].children[0].children[1]');
    expect(count(tree)).toBe(5);
    const loaded = fromDetail([
      {
        label: 'Seite',
        targetType: 'content',
        targetId: 7,
        url: 'ignored',
        openInNewTab: true,
        target: { title: 'Seite', kind: 'page', status: 'published', missing: false },
        children: [],
      },
    ]);
    expect(toInput(loaded)).toEqual([
      {
        label: 'Seite',
        targetType: 'content',
        targetId: 7,
        url: undefined,
        openInNewTab: true,
        children: [],
      },
    ]);
  });
});
