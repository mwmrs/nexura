import { describe, expect, it } from 'vitest';
import { bytes, count } from './format';

describe('format', () => {
  it('formats counts and sizes in German', () => {
    expect(count(1234567)).toBe('1.234.567');
    expect(bytes(512)).toBe('512 Byte');
    expect(bytes(2_500_000)).toBe('2,5 MB');
    expect(bytes(1_000_000_000)).toBe('1 GB');
  });
});
