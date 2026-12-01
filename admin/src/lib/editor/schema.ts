import { mergeAttributes, Node, type AnyExtension, type Attribute } from '@tiptap/core';
import Highlight from '@tiptap/extension-highlight';
import BaseLink from '@tiptap/extension-link';
import { OrderedList as BaseOrderedList } from '@tiptap/extension-list';
import Subscript from '@tiptap/extension-subscript';
import Superscript from '@tiptap/extension-superscript';
import { Table, TableCell, TableHeader, TableRow } from '@tiptap/extension-table';
import StarterKit from '@tiptap/starter-kit';
import type { Node as PmNode } from '@tiptap/pm/model';
import { t } from '../i18n';
import { KIND_BADGES, kindOf, lookup } from '../media/media';
import { isAllowedUrl } from './urls';

// The document schema of SPEC §7.1. The server validates every saved document against an
// allowlist (DocumentSchema) and rejects unknown attributes, so each node here has exactly the
// attributes the server knows; pasted HTML cannot add others. schema.test.ts checks both sides
// against core's all-blocks fixture.

export const ALIGNS = ['content', 'wide', 'full'] as const;
export type Align = (typeof ALIGNS)[number];
export const CALLOUT_VARIANTS = ['info', 'warning', 'success'] as const;
export const BUTTON_VARIANTS = ['primary', 'secondary'] as const;

/** An attribute kept in a `data-` attribute, so that copy and paste inside the editor keep it. */
function data(name: string, fallback: unknown = null, json = false): Attribute {
  return {
    default: fallback,
    parseHTML: (element) => {
      const value = element.getAttribute(`data-${name}`);
      if (value === null) {
        return fallback;
      }
      if (!json) {
        return value;
      }
      try {
        return JSON.parse(value);
      } catch {
        return fallback;
      }
    },
    renderHTML: (attrs) => {
      const value = attrs[name];
      return value === null || value === undefined
        ? {}
        : { [`data-${name}`]: json ? JSON.stringify(value) : String(value) };
    },
  };
}

function oneOf(value: string | null, allowed: readonly string[]): string | null {
  return value !== null && allowed.includes(value) ? value : null;
}

const align: Attribute = {
  default: null,
  parseHTML: (element) => oneOf(element.getAttribute('data-align'), ALIGNS),
  renderHTML: (attrs) => (attrs.align ? { 'data-align': attrs.align } : {}),
};

/** A block without editable content; the sidebar edits its attributes (BlockSettings). */
function atom(name: string, label: (attrs: Record<string, unknown>) => string) {
  return {
    name,
    group: 'block',
    atom: true,
    selectable: true,
    draggable: true,
    parseHTML() {
      return [{ tag: `div[data-type="${name}"]` }];
    },
    renderHTML({
      node,
      HTMLAttributes,
    }: {
      node: { attrs: Record<string, unknown> };
      HTMLAttributes: Record<string, unknown>;
    }) {
      return [
        'div',
        mergeAttributes(HTMLAttributes, { 'data-type': name, class: `nx-ed-atom nx-ed-${name}` }),
        label(node.attrs),
      ] as const;
    },
  };
}

function text(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

type MediaBlock = 'image' | 'gallery' | 'audio' | 'video';

function mediaIds(name: MediaBlock, attrs: Record<string, unknown>): string[] {
  if (name !== 'gallery') {
    return text(attrs.mediaId) ? [text(attrs.mediaId)] : [];
  }
  return Array.isArray(attrs.mediaIds)
    ? attrs.mediaIds.filter((id): id is string => typeof id === 'string')
    : [];
}

/**
 * Shows a media block with previews from the library (audio and video by name). The images arrive later, so
 * the view is only redrawn when the media, caption or layout change; alt texts are updated in place.
 */
function mediaView(name: MediaBlock) {
  return ({ node }: { node: PmNode }) => {
    const dom = document.createElement('div');
    dom.dataset.type = name;
    dom.className = `nx-ed-atom nx-ed-media nx-ed-${name}`;
    let shown = '';
    let images: { img: HTMLImageElement; alt: string }[] = [];

    function setAlts(attrs: Record<string, unknown>) {
      for (const image of images) {
        image.img.alt = text(attrs.alt) || image.alt;
      }
    }

    function draw(attrs: Record<string, unknown>) {
      const ids = mediaIds(name, attrs);
      const caption = name !== 'gallery' ? text(attrs.caption) : '';
      const key = JSON.stringify([ids, caption, attrs.columns ?? null, attrs.align ?? null]);
      if (key === shown) {
        setAlts(attrs);
        return;
      }
      shown = key;
      images = [];
      for (const [attr, value] of [
        ['align', attrs.align],
        ['columns', attrs.columns],
      ] as const) {
        if (value === null || value === undefined) {
          delete dom.dataset[attr];
        } else {
          dom.dataset[attr] = String(value);
        }
      }
      const items = ids.map((id) => {
        const item = document.createElement('span');
        item.className = 'nx-ed-media-item';
        void lookup(id).then((media) => {
          if (shown !== key) {
            return;
          }
          if (name === 'audio' || name === 'video') {
            item.textContent =
              media && kindOf(media) === name
                ? `${KIND_BADGES[name]}: ${media.filename}`
                : t('block.mediaMissing');
          } else if (media?.thumbnailUrl) {
            const img = document.createElement('img');
            img.src = media.thumbnailUrl;
            img.width = media.width ?? 0;
            img.height = media.height ?? 0;
            images.push({ img, alt: media.alt ?? '' });
            setAlts(attrs);
            item.replaceChildren(img);
          } else {
            item.textContent = t('block.imageMissing');
          }
        });
        return item;
      });
      const children: HTMLElement[] = [...items];
      if (caption) {
        const figcaption = document.createElement('span');
        figcaption.className = 'nx-ed-caption';
        figcaption.textContent = caption;
        children.push(figcaption);
      }
      dom.replaceChildren(...children);
    }

    draw(node.attrs);
    return {
      dom,
      update(updated: PmNode) {
        if (updated.type !== node.type) {
          return false;
        }
        draw(updated.attrs);
        return true;
      },
    };
  };
}

export const Image = Node.create({
  ...atom('image', (attrs) => `Bild ${text(attrs.alt) || text(attrs.mediaId)}`),
  addAttributes() {
    return { mediaId: data('media-id'), alt: data('alt'), caption: data('caption'), align };
  },
  addNodeView() {
    return mediaView('image');
  },
});

export const Gallery = Node.create({
  ...atom('gallery', (attrs) => {
    const ids = Array.isArray(attrs.mediaIds) ? attrs.mediaIds.length : 0;
    return `Galerie mit ${ids} ${ids === 1 ? 'Bild' : 'Bildern'}`;
  }),
  addAttributes() {
    return { mediaIds: data('media-ids', [], true), columns: data('columns', null, true), align };
  },
  addNodeView() {
    return mediaView('gallery');
  },
});

export const Audio = Node.create({
  ...atom('audio', (attrs) => `Audio ${text(attrs.mediaId)}`),
  addAttributes() {
    return { mediaId: data('media-id'), caption: data('caption') };
  },
  addNodeView() {
    return mediaView('audio');
  },
});

export const Video = Node.create({
  ...atom('video', (attrs) => `Video ${text(attrs.mediaId)}`),
  addAttributes() {
    return { mediaId: data('media-id'), caption: data('caption'), align };
  },
  addNodeView() {
    return mediaView('video');
  },
});

export const Embed = Node.create({
  ...atom('embed', (attrs) => `Video ${text(attrs.url)}`),
  addAttributes() {
    return {
      url: data('url'),
      caption: data('caption'),
      height: data('height', null, true),
      title: data('title'),
      align,
    };
  },
});

export const Button = Node.create({
  ...atom('button', (attrs) => text(attrs.text) || 'Button'),
  addAttributes() {
    return { text: data('text'), url: data('url'), variant: data('variant') };
  },
});

/** Raw HTML (admins only, sanitized on the server); shown as source, never as markup. */
export const Html = Node.create({
  ...atom('html', (attrs) => text(attrs.html)),
  addAttributes() {
    return { html: data('html', '') };
  },
});

export const Callout = Node.create({
  name: 'callout',
  group: 'block',
  content: 'block+',
  defining: true,
  draggable: true,
  addAttributes() {
    return {
      variant: {
        default: 'info',
        parseHTML: (element) =>
          oneOf(element.getAttribute('data-variant'), CALLOUT_VARIANTS) ?? 'info',
        renderHTML: (attrs) => ({ 'data-variant': attrs.variant }),
      },
    };
  },
  parseHTML() {
    return [{ tag: 'div[data-type="callout"]' }];
  },
  renderHTML({ node, HTMLAttributes }) {
    return [
      'div',
      mergeAttributes(HTMLAttributes, {
        'data-type': 'callout',
        class: `nx-ed-callout nx-ed-callout-${node.attrs.variant}`,
      }),
      0,
    ];
  },
});

export const Columns = Node.create({
  name: 'columns',
  group: 'block',
  content: 'column{2,3}',
  isolating: true,
  draggable: true,
  addAttributes() {
    return { align };
  },
  parseHTML() {
    return [{ tag: 'div[data-type="columns"]' }];
  },
  renderHTML({ node, HTMLAttributes }) {
    return [
      'div',
      mergeAttributes(HTMLAttributes, {
        'data-type': 'columns',
        class: `nx-ed-columns nx-ed-columns-${node.childCount}`,
      }),
      0,
    ];
  },
});

export const Column = Node.create({
  name: 'column',
  content: 'block+',
  isolating: true,
  parseHTML() {
    return [{ tag: 'div[data-type="column"]' }];
  },
  renderHTML({ HTMLAttributes }) {
    return [
      'div',
      mergeAttributes(HTMLAttributes, { 'data-type': 'column', class: 'nx-ed-column' }),
      0,
    ];
  },
});

// Tiptap renders column widths as style attributes, which the CSP blocks; widths are not
// rendered on the site either. In the editor, TableView sets them through CSSOM.
const AlignedTable = Table.extend({
  addAttributes() {
    return { align };
  },
  renderHTML({ HTMLAttributes }) {
    return ['table', mergeAttributes(this.options.HTMLAttributes, HTMLAttributes), ['tbody', 0]];
  },
});

// Without Tiptap's text alignment per cell, which the schema does not know.
const cellAttributes = {
  colspan: { default: 1 },
  rowspan: { default: 1 },
  colwidth: {
    default: null,
    parseHTML: (element: HTMLElement) => {
      const value = element.getAttribute('colwidth');
      return value ? value.split(',').map((width) => parseInt(width, 10)) : null;
    },
  },
};
const Cell = TableCell.extend({ addAttributes: () => cellAttributes });
const Header = TableHeader.extend({ addAttributes: () => cellAttributes });

// Without the list style type, which the schema does not know.
const OrderedList = BaseOrderedList.extend({
  addAttributes() {
    return {
      start: {
        default: 1,
        parseHTML: (element) => {
          const start = parseInt(element.getAttribute('start') ?? '', 10);
          return start >= 1 ? start : 1;
        },
      },
    };
  },
});

// Only href and target (_blank); links open in the same tab unless the author asks otherwise.
const Link = BaseLink.extend({
  addAttributes() {
    return {
      href: { default: null, parseHTML: (element) => element.getAttribute('href') },
      target: {
        default: null,
        parseHTML: (element) => (element.getAttribute('target') === '_blank' ? '_blank' : null),
      },
    };
  },
}).configure({
  openOnClick: false,
  defaultProtocol: 'https',
  HTMLAttributes: { rel: 'noopener noreferrer', class: null, target: null },
  isAllowedUri: (url) => isAllowedUrl(url),
});

/** The extensions of the editor (SPEC §7.1). */
export function extensions(): AnyExtension[] {
  return [
    StarterKit.configure({
      heading: { levels: [2, 3, 4, 5, 6] },
      orderedList: false,
      link: false,
      trailingNode: false,
    }),
    OrderedList,
    Link,
    Highlight,
    Subscript,
    Superscript,
    AlignedTable,
    TableRow,
    Header,
    Cell,
    Image,
    Gallery,
    Audio,
    Video,
    Embed,
    Columns,
    Column,
    Callout,
    Button,
    Html,
  ];
}
