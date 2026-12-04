<script lang="ts">
  import { shellIsCurrent } from './build';
  import { t } from './i18n';

  // Checked on load and whenever the tab becomes visible again, not by polling.
  let outdated = $state(false);

  async function check() {
    if (!outdated && !(await shellIsCurrent())) {
      outdated = true;
    }
  }

  $effect(() => {
    void check();
    const onVisible = () => {
      if (document.visibilityState === 'visible') {
        void check();
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => document.removeEventListener('visibilitychange', onVisible);
  });
</script>

{#if outdated}
  <div
    role="status"
    class="mb-4 flex flex-wrap items-center gap-3 rounded border border-blue-300 bg-blue-50 px-3 py-2 text-blue-900"
  >
    <span>{t('update.text')}</span>
    <button
      type="button"
      class="rounded border border-blue-400 bg-white px-3 py-1 hover:bg-blue-100"
      onclick={() => location.reload()}>{t('update.reload')}</button
    >
  </div>
{/if}
