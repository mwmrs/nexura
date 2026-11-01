import { problemMessage, REAUTH_REQUIRED, ruleMessage, type Outcome } from './api/problem';

export interface BulkFailure {
  name: string;
  reason: string;
}

export interface BulkResult {
  done: number;
  failed: BulkFailure[];
}

/**
 * Runs an action for each selected entry, one request after the other (the API has no bulk
 * endpoint; each request carries the entry's own version). Stops at a missing re-authentication,
 * because the browser is then on its way to the re-auth page.
 */
export async function runBulk<T>(
  items: readonly T[],
  name: (item: T) => string,
  action: (item: T) => Promise<Outcome<unknown>>,
): Promise<BulkResult> {
  const result: BulkResult = { done: 0, failed: [] };
  for (const item of items) {
    let outcome: Outcome<unknown>;
    try {
      outcome = await action(item);
    } catch {
      outcome = { ok: false, problem: { status: 0, type: 'about:blank', errors: [] } };
    }
    if (outcome.ok) {
      result.done++;
      continue;
    }
    if (outcome.problem.type === REAUTH_REQUIRED) {
      break;
    }
    const detail = outcome.problem.errors[0];
    result.failed.push({
      name: name(item),
      reason: detail ? ruleMessage(detail.message) : problemMessage(outcome.problem),
    });
  }
  return result;
}
