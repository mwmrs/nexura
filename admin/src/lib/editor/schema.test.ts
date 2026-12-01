import { Editor, type JSONContent } from '@tiptap/core';
import { readFileSync } from 'node:fs';
import { afterEach, describe, expect, it } from 'vitest';
import { extensions } from './schema';

// core's fixture with every block type, mark and attribute; DocumentSchemaTest accepts it.
const FIXTURE = JSON.parse(
  readFileSync('../core/src/test/resources/render/all-blocks.json', 'utf8'),
) as JSONContent;

// Attributes per node and mark that DocumentSchema allows. Everything else is rejected with 422.
const NODE_ATTRS: Record<string, string[]> = {
  doc: [],
  paragraph: [],
  text: [],
  hardBreak: [],
  heading: ['level'],
  bulletList: [],
  orderedList: ['start'],
  listItem: [],
  blockquote: [],
  codeBlock: ['language'],
  horizontalRule: [],
  image: ['mediaId', 'alt', 'caption', 'align'],
  gallery: ['mediaIds', 'columns', 'align'],
  audio: ['mediaId', 'caption'],
  video: ['mediaId', 'caption', 'align'],
  embed: ['url', 'caption', 'height', 'title', 'align'],
  table: ['align'],
  tableRow: [],
  tableHeader: ['colspan', 'rowspan', 'colwidth'],
  tableCell: ['colspan', 'rowspan', 'colwidth'],
  columns: ['align'],
  column: [],
  callout: ['variant'],
  button: ['text', 'url', 'variant'],
  html: ['html'],
};
const MARK_ATTRS: Record<string, string[]> = {
  bold: [],
  italic: [],
  underline: [],
  strike: [],
  code: [],
  link: ['href', 'target'],
  highlight: [],
  subscript: [],
  superscript: [],
};

/** Drops null attributes (the server ignores them) and the default cell spans; sorts marks. */
function normalize(node: JSONContent): JSONContent {
  const result: JSONContent = { ...node };
  if (node.attrs) {
    const attrs = Object.fromEntries(
      Object.entries(node.attrs).filter(
        ([key, value]) =>
          value !== null && !((key === 'colspan' || key === 'rowspan') && value === 1),
      ),
    );
    if (Object.keys(attrs).length > 0) {
      result.attrs = attrs;
    } else {
      delete result.attrs;
    }
  }
  if (node.marks) {
    result.marks = node.marks
      .map((mark) => normalize(mark as JSONContent) as typeof mark)
      .sort((a, b) => a.type.localeCompare(b.type));
  }
  if (node.content) {
    result.content = node.content.map(normalize);
  }
  return result;
}

describe('editor schema', () => {
  let editor: Editor | null = null;

  afterEach(() => {
    editor?.destroy();
    editor = null;
  });

  function create(content: JSONContent): Editor {
    editor = new Editor({
      element: document.createElement('div'),
      extensions: extensions(),
      content,
      injectCSS: false,
    });
    return editor;
  }

  it('keeps every block of the server fixture unchanged', () => {
    expect(normalize(create(FIXTURE).getJSON())).toEqual(normalize(FIXTURE));
  });

  it('has exactly the nodes, marks and attributes the server allows', () => {
    const { schema } = create({ type: 'doc', content: [{ type: 'paragraph' }] });
    expect(Object.keys(schema.nodes).sort()).toEqual(Object.keys(NODE_ATTRS).sort());
    expect(Object.keys(schema.marks).sort()).toEqual(Object.keys(MARK_ATTRS).sort());
    for (const [name, type] of Object.entries(schema.nodes)) {
      expect(Object.keys(type.spec.attrs ?? {}).sort(), name).toEqual(
        [...NODE_ATTRS[name]!].sort(),
      );
    }
    for (const [name, type] of Object.entries(schema.marks)) {
      expect(Object.keys(type.spec.attrs ?? {}).sort(), name).toEqual(
        [...MARK_ATTRS[name]!].sort(),
      );
    }
  });

  it('drops foreign attributes from pasted HTML', () => {
    const doc =
      create({ type: 'doc', content: [{ type: 'paragraph' }] }).commands.setContent(
        '<ol type="a" start="2"><li><p><a href="https://example.org" class="x" title="t" rel="nofollow">x</a></p></li></ol>' +
          '<table><tr><td style="text-align: right">y</td></tr></table>',
      ) && editor!.getJSON();
    const list = (doc as JSONContent).content![0]!;
    expect(list.attrs).toEqual({ start: 2 });
    expect(list.content![0]!.content![0]!.content![0]!.marks).toEqual([
      { type: 'link', attrs: { href: 'https://example.org', target: null } },
    ]);
    expect(
      normalize((doc as JSONContent).content![1]!).content![0]!.content![0]!.attrs,
    ).toBeUndefined();
  });

  it('rejects links with other schemes', () => {
    create({ type: 'doc', content: [{ type: 'paragraph' }] }).commands.setContent(
      '<p><a href="javascript:alert(1)">x</a></p>',
    );
    expect(editor!.getJSON().content![0]!.content![0]!.marks).toBeUndefined();
  });

  // Copying serializes through renderHTML. The table's column widths in the editor go through
  // CSSOM (TableView), which the CSP allows but jsdom cannot tell apart from an attribute.
  it('serializes without style attributes (CSP)', () => {
    expect(create(FIXTURE).getHTML()).not.toMatch(/\sstyle=/);
  });
});
