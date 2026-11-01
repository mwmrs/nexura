import { describe, expect, it, vi } from 'vitest';
import { REAUTH_REQUIRED } from './api/problem';
import { runBulk } from './bulk';

describe('runBulk', () => {
  it('runs one after the other and collects the failures', async () => {
    const order: number[] = [];
    const result = await runBulk(
      [1, 2, 3],
      (n) => `Nr. ${n}`,
      async (n) => {
        order.push(n);
        if (n === 2) {
          return {
            ok: false,
            problem: {
              status: 422,
              type: 'about:blank',
              errors: [{ field: 'id', message: 'the page still has child pages' }],
            },
          };
        }
        if (n === 3) {
          throw new Error('offline');
        }
        return { ok: true, data: null, response: new Response(null) };
      },
    );
    expect(order).toEqual([1, 2, 3]);
    expect(result.done).toBe(1);
    expect(result.failed).toEqual([
      { name: 'Nr. 2', reason: 'Die Seite hat noch Unterseiten.' },
      { name: 'Nr. 3', reason: expect.stringMatching(/fehlgeschlagen/) },
    ]);
  });

  it('stops when a re-authentication is needed', async () => {
    const action = vi.fn(async () => ({
      ok: false as const,
      problem: { status: 403, type: REAUTH_REQUIRED, errors: [] },
    }));
    const result = await runBulk([1, 2], String, action);
    expect(action).toHaveBeenCalledOnce();
    expect(result).toEqual({ done: 0, failed: [] });
  });
});
