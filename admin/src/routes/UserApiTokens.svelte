<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { dateTime } from '../lib/format';
  import { t } from '../lib/i18n';
  import { Resource } from '../lib/resource.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';

  type ApiTokenList = components['schemas']['ApiTokenList'];
  type ApiTokenSummary = components['schemas']['ApiTokenSummary'];

  const DAYS = [30, 90, 365];

  // `user` only serves to reload the list after changes to the account (role, state, sessions).
  let { userId, user }: { userId: number; user: unknown } = $props();

  const tokens = new Resource<ApiTokenList>();
  let createOpen = $state(false);
  let name = $state('');
  let days = $state(365);
  let createProblem = $state<Problem | null>(null);
  let issued = $state('');
  let error = $state('');
  let revoking = $state<ApiTokenSummary | null>(null);
  let revokeOpen = $state(false);

  const createErrors = $derived(fieldErrors(createProblem));

  $effect(() => {
    const current = userId;
    void user;
    load(current);
  });

  function load(id: number) {
    void tokens.load(() =>
      api.GET('/api/v1/users/{id}/api-tokens', { params: { path: { id } } }),
    );
  }

  function openCreate() {
    name = '';
    days = 365;
    createProblem = null;
    createOpen = true;
  }

  async function create(): Promise<boolean> {
    const outcome = await send(
      api.POST('/api/v1/users/{id}/api-tokens', {
        params: { path: { id: userId } },
        body: { name: name.trim(), days },
      }),
    );
    if (!outcome.ok) {
      createProblem = outcome.problem;
      return false;
    }
    issued = outcome.data.token;
    error = '';
    load(userId);
    return true;
  }

  function askRevoke(token: ApiTokenSummary) {
    revoking = token;
    revokeOpen = true;
  }

  async function revoke() {
    if (revoking === null) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/users/{id}/api-tokens/{tokenId}', {
        params: { path: { id: userId, tokenId: revoking.id } },
      }),
    );
    error = outcome.ok ? '' : problemMessage(outcome.problem);
    load(userId);
  }
</script>

{#if tokens.value && (tokens.value.allowed || tokens.value.items.length > 0)}
  <section class="rounded border border-gray-200 bg-white p-4">
    <h2 class="mb-2 font-semibold">{t('apiToken.title')}</h2>
    <Alert message={error} />
    {#if issued}
      <div class="mb-3 rounded border border-green-300 bg-green-50 p-2 text-sm">
        <p class="mb-1">{t('apiToken.issued')}</p>
        <input
          aria-label={t('apiToken.title')}
          readonly
          class="w-full rounded border border-gray-300 px-2 py-1 font-mono text-xs"
          value={issued}
          onfocus={(event) => event.currentTarget.select()}
        />
        <button type="button" class="mt-1 text-primary hover:underline" onclick={() => (issued = '')}
          >{t('apiToken.hide')}</button
        >
      </div>
    {/if}
    {#if tokens.value.items.length === 0}
      <p class="text-sm text-gray-600">{t('apiToken.none')}</p>
    {:else}
      <ul class="space-y-2 text-sm">
        {#each tokens.value.items as token (token.id)}
          <li>
            <span class="font-medium">{token.name}</span>
            <span class="block text-gray-600"
              >{t('apiToken.expires', { date: dateTime(token.expiresAt) })} ·
              {t('apiToken.lastUsed', {
                date: dateTime(token.lastUsedAt) || t('common.never'),
              })}</span
            >
            <button
              type="button"
              class="text-red-700 hover:underline"
              onclick={() => askRevoke(token)}>{t('apiToken.revoke')}</button
            >
          </li>
        {/each}
      </ul>
    {/if}
    {#if tokens.value.allowed}
      <button type="button" class="mt-2 text-primary hover:underline" onclick={openCreate}
        >{t('apiToken.create')}</button
      >
    {/if}
  </section>
{/if}

<FormDialog
  bind:open={createOpen}
  title={t('apiToken.create')}
  submitLabel={t('apiToken.createSubmit')}
  error={createProblem && !createErrors.name && !createErrors.days
    ? (createErrors.id ?? problemMessage(createProblem))
    : ''}
  onsubmit={create}
>
  <p class="mb-4 text-sm">{t('apiToken.hint')}</p>
  <Field id="api-token-name" label={t('apiToken.name')} error={createErrors.name}>
    <input
      id="api-token-name"
      autocomplete="off"
      maxlength="100"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={name}
    />
  </Field>
  <Field id="api-token-days" label={t('apiToken.days')} error={createErrors.days}>
    <select
      id="api-token-days"
      class="w-full rounded border border-gray-300 px-2 py-1.5"
      bind:value={days}
    >
      {#each DAYS as value (value)}
        <option {value}>{t('apiToken.daysOption', { days: String(value) })}</option>
      {/each}
    </select>
  </Field>
</FormDialog>

<ConfirmDialog
  bind:open={revokeOpen}
  title={t('apiToken.revokeConfirm', { name: revoking?.name ?? '' })}
  confirmLabel={t('apiToken.revoke')}
  onconfirm={revoke}
/>
