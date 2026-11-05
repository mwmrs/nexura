import type { components } from '../api/schema';
import type { MessageKey } from '../i18n/de';

type MenuItemDetail = components['schemas']['MenuItemDetail'];
type MenuItemInput = components['schemas']['MenuItemInput'];

/** Levels the site renders; the server rejects deeper menus. */
export const MAX_DEPTH = 4;

/** A menu item in the editing form; {@link key} only identifies it for the view. */
export interface EditItem {
  key: number;
  label: string;
  targetType: components['schemas']['TargetType'];
  targetId?: number;
  url?: string;
  openInNewTab: boolean;
  /** What the server reported for the target; null for links. */
  target: components['schemas']['MenuTarget'] | null;
  children: EditItem[];
}

/** Position in the tree: the index on each level. */
export type Path = readonly number[];

const KINDS: Record<string, MessageKey> = {
  post: 'menu.kind.post',
  page: 'menu.kind.page',
  category: 'menu.kind.category',
  tag: 'menu.kind.tag',
};

/** The text key for a target kind of the server; undefined for unknown ones. */
export function kindKey(kind: string | undefined): MessageKey | undefined {
  return kind === undefined ? undefined : KINDS[kind];
}

let nextKey = 1;

export function newKey(): number {
  return nextKey++;
}

export function fromDetail(items: MenuItemDetail[]): EditItem[] {
  return items.map((item) => ({
    key: newKey(),
    label: item.label,
    targetType: item.targetType,
    targetId: item.targetId,
    url: item.url,
    openInNewTab: item.openInNewTab,
    target: item.target ?? null,
    children: fromDetail(item.children),
  }));
}

export function toInput(items: EditItem[]): MenuItemInput[] {
  return items.map((item) => ({
    label: item.label,
    targetType: item.targetType,
    targetId: item.targetType === 'url' ? undefined : item.targetId,
    url: item.targetType === 'url' ? item.url : undefined,
    openInNewTab: item.openInNewTab,
    children: toInput(item.children),
  }));
}

/** The field prefix the server uses in its errors, e.g. {@code items[1].children[0]}. */
export function fieldPath(path: Path): string {
  return path.map((index, level) => `${level === 0 ? 'items' : '.children'}[${index}]`).join('');
}

export function count(items: EditItem[]): number {
  return items.reduce((sum, item) => sum + 1 + count(item.children), 0);
}

/** Levels below and including the item: 1 without children. */
function height(item: EditItem): number {
  return 1 + Math.max(0, ...item.children.map(height));
}

function siblings(items: EditItem[], path: Path): EditItem[] {
  let level = items;
  for (const index of path.slice(0, -1)) {
    level = level[index]!.children;
  }
  return level;
}

/** A copy of the tree in which the list holding {@code path} is replaced. */
function withSiblings(
  items: EditItem[],
  path: Path,
  change: (list: EditItem[]) => EditItem[],
): EditItem[] {
  if (path.length === 1) {
    return change(items);
  }
  const [first, ...rest] = path as [number, ...number[]];
  return items.map((item, index) =>
    index === first ? { ...item, children: withSiblings(item.children, rest, change) } : item,
  );
}

export function itemAt(items: EditItem[], path: Path): EditItem {
  return siblings(items, path)[path.at(-1)!]!;
}

export function replace(items: EditItem[], path: Path, item: EditItem): EditItem[] {
  const index = path.at(-1)!;
  return withSiblings(items, path, (list) => list.map((old, i) => (i === index ? item : old)));
}

export function append(items: EditItem[], item: EditItem): EditItem[] {
  return [...items, item];
}

export function remove(items: EditItem[], path: Path): EditItem[] {
  const index = path.at(-1)!;
  return withSiblings(items, path, (list) => list.filter((_, i) => i !== index));
}

export function canMoveUp(path: Path): boolean {
  return path.at(-1)! > 0;
}

export function canMoveDown(items: EditItem[], path: Path): boolean {
  return path.at(-1)! < siblings(items, path).length - 1;
}

function swap(items: EditItem[], path: Path, offset: number): EditItem[] {
  const index = path.at(-1)!;
  return withSiblings(items, path, (list) => {
    const copy = [...list];
    [copy[index], copy[index + offset]] = [copy[index + offset]!, copy[index]!];
    return copy;
  });
}

export function moveUp(items: EditItem[], path: Path): EditItem[] {
  return canMoveUp(path) ? swap(items, path, -1) : items;
}

export function moveDown(items: EditItem[], path: Path): EditItem[] {
  return canMoveDown(items, path) ? swap(items, path, 1) : items;
}

/** Indenting makes the item the last child of its previous sibling, if the depth allows it. */
export function canIndent(items: EditItem[], path: Path): boolean {
  return canMoveUp(path) && path.length + height(itemAt(items, path)) <= MAX_DEPTH;
}

export function indent(items: EditItem[], path: Path): EditItem[] {
  if (!canIndent(items, path)) {
    return items;
  }
  const index = path.at(-1)!;
  const item = itemAt(items, path);
  return withSiblings(items, path, (list) =>
    list
      .map((sibling, i) =>
        i === index - 1 ? { ...sibling, children: [...sibling.children, item] } : sibling,
      )
      .filter((_, i) => i !== index),
  );
}

export function canOutdent(path: Path): boolean {
  return path.length > 1;
}

/** Outdenting places the item right after its parent; its children move with it. */
export function outdent(items: EditItem[], path: Path): EditItem[] {
  if (!canOutdent(path)) {
    return items;
  }
  const item = itemAt(items, path);
  const parentPath = path.slice(0, -1);
  const parentIndex = parentPath.at(-1)!;
  const without = remove(items, path);
  return withSiblings(without, parentPath, (list) => [
    ...list.slice(0, parentIndex + 1),
    item,
    ...list.slice(parentIndex + 1),
  ]);
}
