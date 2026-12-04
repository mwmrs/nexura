<script lang="ts">
  import { DropdownMenu } from 'bits-ui';
  import { t } from './i18n';
  import { activePath, isActive, navFor, pluginNav } from './nav';
  import { BASE, type Router } from './router.svelte';
  import { isStaff, logout, session } from './session.svelte';
  import LogoutError from './LogoutError.svelte';
  import UpdateHint from './UpdateHint.svelte';
  import NotFound from '../routes/NotFound.svelte';

  let { router }: { router: Router } = $props();

  const me = $derived(session.me!);
  const items = $derived(
    isStaff(me.role) ? [...navFor(me.role), ...pluginNav(me.pluginPages ?? [])] : [],
  );
  const current = $derived(router.current);
</script>

<div class="min-h-screen md:grid md:grid-cols-[14rem_1fr]">
  <nav
    aria-label={t('nav.label')}
    class="border-b border-gray-200 bg-white p-4 md:border-r md:border-b-0"
  >
    <p class="mb-4 text-lg font-semibold">{t('app.title')}</p>
    <ul class="space-y-1">
      {#each items as item (item.path)}
        {@const href = BASE + item.path}
        <li>
          <a
            {href}
            class="block rounded px-3 py-2 hover:bg-gray-100"
            class:font-semibold={isActive(item, activePath(current))}
            aria-current={isActive(item, activePath(current)) ? 'page' : undefined}
            >{item.text ?? t(item.label)}</a
          >
        </li>
      {/each}
      <li>
        <a href="/" class="block rounded px-3 py-2 text-gray-600 hover:bg-gray-100"
          >{t('nav.website')}</a
        >
      </li>
    </ul>
  </nav>
  <div>
    <header class="flex justify-end border-b border-gray-200 bg-white px-6 py-3">
      <DropdownMenu.Root>
        <DropdownMenu.Trigger class="rounded px-3 py-1 hover:bg-gray-100"
          >{me.displayName}</DropdownMenu.Trigger
        >
        <DropdownMenu.Portal>
          <DropdownMenu.Content class="min-w-40 rounded border border-gray-200 bg-white p-1 shadow">
            <DropdownMenu.Item
              class="cursor-pointer rounded px-3 py-2 data-highlighted:bg-gray-100"
              onSelect={() => router.navigate(BASE + '/profile')}
              >{t('session.profile')}</DropdownMenu.Item
            >
            <DropdownMenu.Item
              class="cursor-pointer rounded px-3 py-2 data-highlighted:bg-gray-100"
              onSelect={logout}>{t('session.logout')}</DropdownMenu.Item
            >
          </DropdownMenu.Content>
        </DropdownMenu.Portal>
      </DropdownMenu.Root>
    </header>
    <main class="p-6">
      <UpdateHint />
      <LogoutError />
      {#if current}
        {#await current.route.load() then page}
          <page.default {...current.route.props} params={current.params} {router} />
        {/await}
      {:else}
        <NotFound />
      {/if}
    </main>
  </div>
</div>
