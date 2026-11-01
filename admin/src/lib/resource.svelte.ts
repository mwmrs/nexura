/**
 * Data loaded for a page. Only the latest load counts, so a slow answer for an old filter
 * cannot overwrite the current one.
 */
export class Resource<T> {
  value = $state<T | null>(null);
  failed = $state(false);
  loading = $state(true);
  #latest = 0;

  async load(fetch: () => Promise<{ data?: T; response: Response }>): Promise<void> {
    const call = ++this.#latest;
    this.loading = true;
    try {
      const { data, response } = await fetch();
      if (call === this.#latest) {
        this.value = response.ok ? (data ?? null) : null;
        this.failed = !response.ok;
      }
    } catch {
      if (call === this.#latest) {
        this.value = null;
        this.failed = true;
      }
    } finally {
      if (call === this.#latest) {
        this.loading = false;
      }
    }
  }
}
