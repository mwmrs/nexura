import type { components } from './api/schema';

export type ContentFormat = components['schemas']['ContentFormat'];

/** Journalistic formats of posts, in the order the editor offers them (SPEC §5.2). */
export const FORMATS: readonly ContentFormat[] = [
  'breaking',
  'liveblog',
  'video',
  'commentary',
  'analysis',
  'opinion',
  'faq',
  'background',
  'interview',
  'feature',
  'fact-check',
];
