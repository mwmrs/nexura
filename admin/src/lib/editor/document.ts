import type { JSONContent } from '@tiptap/core';
import { isAllowedUrl, isEmbedUrl } from './urls';

export const EMPTY_DOC: JSONContent = { type: 'doc', content: [{ type: 'paragraph' }] };

/**
 * The document without null attributes and empty attribute objects. The server ignores them;
 * leaving them out keeps requests small and lets an unchanged document compare equal.
 */
export function clean(node: JSONContent): JSONContent {
  const result: JSONContent = { type: node.type };
  if (node.attrs) {
    const attrs = Object.fromEntries(
      Object.entries(node.attrs).filter(([, value]) => value !== null && value !== undefined),
    );
    if (Object.keys(attrs).length > 0) {
      result.attrs = attrs;
    }
  }
  if (node.text !== undefined) {
    result.text = node.text;
  }
  if (node.marks && node.marks.length > 0) {
    result.marks = node.marks.map((mark) => clean(mark as JSONContent) as typeof mark);
  }
  if (node.content) {
    result.content = node.content.map(clean);
  }
  return result;
}

function some(node: JSONContent | null | undefined, test: (node: JSONContent) => boolean): boolean {
  return node != null && (test(node) || (node.content ?? []).some((child) => some(child, test)));
}

/** Whether the document has an html block, which only admins may store (DocumentSchema). */
export function hasHtmlBlock(doc: JSONContent | null | undefined): boolean {
  return some(doc, (node) => node.type === 'html');
}

const MEDIA_PATH = /^\/media\/([0-9a-f-]{36})\//;

/** IDs of the media the document shows or links to. */
export function mediaIds(doc: JSONContent | null | undefined): string[] {
  const ids = new Set<string>();
  const link = (url: unknown) => {
    const match = typeof url === 'string' ? MEDIA_PATH.exec(url) : null;
    if (match) {
      ids.add(match[1]!);
    }
  };
  some(doc, (node) => {
    const attrs = node.attrs ?? {};
    if (
      (node.type === 'image' || node.type === 'audio' || node.type === 'video') &&
      typeof attrs.mediaId === 'string'
    ) {
      ids.add(attrs.mediaId);
    } else if (node.type === 'gallery' && Array.isArray(attrs.mediaIds)) {
      attrs.mediaIds.forEach((id: string) => ids.add(id));
    } else if (node.type === 'button') {
      link(attrs.url);
    }
    (node.marks ?? []).forEach((mark) => link(mark.attrs?.href));
    return false;
  });
  return [...ids];
}

export type BlockIssue = 'embedUrl' | 'buttonText' | 'buttonUrl' | 'htmlEmpty';

/**
 * Required block attributes that are missing or invalid, found before saving so that the
 * author gets a clear message instead of the server's schema path. The server checks again.
 */
export function blockIssues(doc: JSONContent | null | undefined): BlockIssue[] {
  const issues = new Set<BlockIssue>();
  const text = (value: unknown) => (typeof value === 'string' ? value.trim() : '');
  some(doc, (node) => {
    const attrs = node.attrs ?? {};
    if (node.type === 'embed' && !isEmbedUrl(text(attrs.url))) {
      issues.add('embedUrl');
    } else if (node.type === 'button') {
      if (text(attrs.text) === '') {
        issues.add('buttonText');
      }
      if (!isAllowedUrl(text(attrs.url))) {
        issues.add('buttonUrl');
      }
    } else if (node.type === 'html' && text(attrs.html) === '') {
      issues.add('htmlEmpty');
    }
    return false;
  });
  return [...issues];
}
