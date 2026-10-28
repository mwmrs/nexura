<script lang="ts">
  import { t } from './i18n';
  import { session } from './session.svelte';
</script>

{#if session.logoutFailed}
  <p role="alert" class="rounded border border-red-300 bg-red-50 px-3 py-2 text-red-800">
    {t('session.logoutFailed')}
  </p>
{/if}
