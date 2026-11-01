<script lang="ts">
  import type { components } from '../lib/api/schema';
  import { t } from '../lib/i18n';

  let { user }: { user: components['schemas']['UserSummary'] } = $props();

  const locked = $derived(
    typeof user.lockedUntil === 'string' && new Date(user.lockedUntil).getTime() > Date.now(),
  );
</script>

<span class="flex flex-wrap gap-1 text-sm">
  {#if !user.active}
    <span class="rounded bg-gray-200 px-2">{t('user.inactive')}</span>
  {/if}
  {#if user.invitationPending}
    <span class="rounded bg-amber-100 px-2 text-amber-900">{t('user.pending')}</span>
  {/if}
  {#if locked}
    <span class="rounded bg-red-100 px-2 text-red-900">{t('user.locked')}</span>
  {/if}
  {#if user.totpEnabled}
    <span class="rounded bg-green-100 px-2 text-green-900">{t('user.totp')}</span>
  {:else if user.active && !user.invitationPending}
    <span class="rounded bg-gray-100 px-2 text-gray-700">{t('user.noTotp')}</span>
  {/if}
</span>
