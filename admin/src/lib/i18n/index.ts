import { de, type MessageKey } from './de';

/** The text for {@code key}; {@code {name}}-style placeholders are filled from {@code params}. */
export function t(key: MessageKey, params: Record<string, string> = {}): string {
  return de[key].replace(/\{(\w+)\}/g, (match, name: string) => params[name] ?? match);
}
