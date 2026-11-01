import '@testing-library/jest-dom/vitest';
import '@testing-library/svelte/vitest';

// ProseMirror measures text through Range and asks for the element at a point; jsdom has neither.
Range.prototype.getClientRects = () => [] as unknown as DOMRectList;
Range.prototype.getBoundingClientRect = () => new DOMRect();
document.elementFromPoint = () => null;
