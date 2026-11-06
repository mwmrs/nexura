<script lang="ts">
  import { t } from '../lib/i18n';
  import { pluginComponent } from '../lib/plugins/pages';
  import type { Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import NotFound from './NotFound.svelte';

  let { router, params }: { router: Router; params: Record<string, string> } = $props();

  // Only pages that the server lists for this user: disabled plugins and other roles get none.
  const entry = $derived(
    session.me?.pluginPages?.find((p) => p.plugin === params.plugin && p.path === params.page),
  );
  const load = $derived(entry ? pluginComponent(entry.plugin, entry.component) : undefined);
</script>

{#if load}
  {#await load()}
    <p aria-busy="true">{t('app.loading')}</p>
  {:then page}
    <page.default {router} />
  {:catch}
    <Alert message={t('common.loadFailed')} />
  {/await}
{:else}
  <NotFound />
{/if}
