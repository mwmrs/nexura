<script lang="ts">
  import { t } from '../i18n';
  import type { Router } from '../router.svelte';

  let { router, total, page, size }: { router: Router; total: number; page: number; size: number } =
    $props();

  const pages = $derived(Math.max(1, Math.ceil(total / size)));

  function href(target: number): string {
    return router.hrefWith({ page: target > 1 ? String(target) : null });
  }
</script>

<nav aria-label={t('pagination.label')} class="mt-4 flex items-center gap-4">
  {#if page > 1}
    <a href={href(page - 1)} class="text-primary underline">{t('pagination.previous')}</a>
  {/if}
  <span class="text-sm text-gray-600"
    >{t('pagination.status', {
      page: String(page),
      pages: String(pages),
      total: String(total),
    })}</span
  >
  {#if page < pages}
    <a href={href(page + 1)} class="text-primary underline">{t('pagination.next')}</a>
  {/if}
</nav>
