<script lang="ts">
  import { t } from './i18n';
  import LogoutError from './LogoutError.svelte';
  import { logout } from './session.svelte';
</script>

<main class="mx-auto max-w-lg p-6">
  <h1 class="mb-2 text-2xl font-semibold">{t('noAccess.title')}</h1>
  <p class="mb-4">{t('noAccess.text')}</p>
  <LogoutError />
  <p class="flex gap-4">
    <a href="/" class="text-primary underline">{t('nav.website')}</a>
    <button type="button" class="text-primary underline" onclick={logout}
      >{t('session.logout')}</button
    >
  </p>
</main>
