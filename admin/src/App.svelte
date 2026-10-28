<script lang="ts">
  import { onMount } from 'svelte';
  import { t } from './lib/i18n';
  import NoAccess from './lib/NoAccess.svelte';
  import { Router } from './lib/router.svelte';
  import { isStaff, loadSession } from './lib/session.svelte';
  import Shell from './lib/Shell.svelte';
  import { routes } from './routes';

  const router = new Router(routes);
  let status = $state<'loading' | 'staff' | 'member' | 'error'>('loading');

  onMount(() => {
    const stop = router.start();
    loadSession()
      .then((me) => {
        // Without a session the API client is already on its way to the login page.
        if (me) {
          status = isStaff(me.role) ? 'staff' : 'member';
        }
      })
      .catch(() => (status = 'error'));
    return stop;
  });
</script>

{#if status === 'staff'}
  <Shell {router} />
{:else if status === 'member'}
  <NoAccess />
{:else if status === 'error'}
  <p class="p-6" role="alert">{t('app.error')}</p>
{:else}
  <p class="p-6" aria-busy="true">{t('app.loading')}</p>
{/if}
