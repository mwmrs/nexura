<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { dateTime, idParam, oneOf } from '../lib/format';
  import { t } from '../lib/i18n';
  import { Resource } from '../lib/resource.svelte';
  import { ROLES, type Role } from '../lib/roles';
  import { BASE, type Router } from '../lib/router.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';
  import UserBadges from './UserBadges.svelte';

  const STATES = ['active', 'inactive'] as const;
  const SIZE = 20;

  let { router }: { router: Router } = $props();

  const filter = $derived.by(() => {
    const query = router.query;
    return {
      q: query.get('q') ?? '',
      role: oneOf(query.get('role'), ROLES),
      state: oneOf(query.get('state'), STATES),
      page: idParam(query.get('page')) ?? 1,
    };
  });

  const list = new Resource<components['schemas']['UserList']>();
  let reloads = $state(0);
  let message = $state('');
  let inviteOpen = $state(false);
  let invite = $state<{ email: string; displayName: string; role: Role }>({
    email: '',
    displayName: '',
    role: 'contributor',
  });
  let problem = $state<Problem | null>(null);
  const errors = $derived(fieldErrors(problem));

  $effect(() => {
    const current = filter;
    void reloads;
    void list.load(() =>
      api.GET('/api/v1/users', {
        params: {
          query: {
            q: current.q || undefined,
            role: current.role,
            active: current.state === undefined ? undefined : current.state === 'active',
            page: current.page,
            size: SIZE,
          },
        },
      }),
    );
  });

  function openInvite() {
    invite = { email: '', displayName: '', role: 'contributor' };
    problem = null;
    inviteOpen = true;
  }

  async function sendInvite(): Promise<boolean> {
    const outcome = await send(
      api.POST('/api/v1/users', {
        body: {
          email: invite.email.trim(),
          displayName: invite.displayName.trim(),
          role: invite.role,
        },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      return false;
    }
    message = t('user.invited');
    reloads++;
    return true;
  }

  function select(name: string) {
    return (event: Event) =>
      router.setQuery({ [name]: (event.currentTarget as HTMLSelectElement).value });
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('user.title')}</h1>
  <button type="button" class="rounded bg-primary px-3 py-1.5 text-white" onclick={openInvite}
    >{t('user.invite')}</button
  >
</div>

<div class="mb-4 flex flex-wrap items-center gap-3">
  <SearchField value={filter.q} onsearch={(q) => router.setQuery({ q }, { replace: true })} />
  <select
    aria-label={t('user.role')}
    class="rounded border border-gray-300 px-2 py-1.5"
    value={filter.role ?? ''}
    onchange={select('role')}
  >
    <option value="">{t('user.role')}: {t('common.all')}</option>
    {#each ROLES as role (role)}
      <option value={role}>{t(`role.${role}`)}</option>
    {/each}
  </select>
  <select
    aria-label={t('user.activeFilter')}
    class="rounded border border-gray-300 px-2 py-1.5"
    value={filter.state ?? ''}
    onchange={select('state')}
  >
    <option value="">{t('user.activeFilter')}: {t('common.all')}</option>
    <option value="active">{t('user.onlyActive')}</option>
    <option value="inactive">{t('user.onlyInactive')}</option>
  </select>
</div>

<Alert kind="success" {message} />

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <div class="overflow-x-auto rounded border border-gray-200 bg-white">
    <table class="w-full text-left">
      <thead class="border-b border-gray-200 bg-gray-50">
        <tr>
          <th scope="col" class="px-3 py-2">{t('user.name')}</th>
          <th scope="col" class="px-3 py-2">{t('user.email')}</th>
          <th scope="col" class="px-3 py-2">{t('user.role')}</th>
          <th scope="col" class="px-3 py-2">{t('user.state')}</th>
          <th scope="col" class="px-3 py-2">{t('user.lastLogin')}</th>
        </tr>
      </thead>
      <tbody>
        {#each list.value.items as user (user.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2">
              <a href="{BASE}/users/{user.id}" class="font-medium text-primary hover:underline"
                >{user.displayName}</a
              >
              <span class="block text-sm text-gray-600">{user.username}</span>
            </td>
            <td class="px-3 py-2">{user.email}</td>
            <td class="px-3 py-2">{t(`role.${user.role}`)}</td>
            <td class="px-3 py-2"><UserBadges {user} /></td>
            <td class="px-3 py-2 whitespace-nowrap">
              {dateTime(user.lastLoginAt) || t('common.never')}
            </td>
          </tr>
        {:else}
          <tr
            ><td colspan="5" class="px-3 py-6 text-center text-gray-600">{t('common.empty')}</td
            ></tr
          >
        {/each}
      </tbody>
    </table>
  </div>
  <Pagination {router} total={list.value.total} page={list.value.page} size={list.value.size} />
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}

<FormDialog
  bind:open={inviteOpen}
  title={t('user.inviteTitle')}
  submitLabel={t('user.invite')}
  error={problem && !errors.email && !errors.displayName && !errors.role
    ? problemMessage(problem)
    : ''}
  onsubmit={sendInvite}
>
  <p class="mb-4 text-sm text-gray-600">{t('user.inviteHint')}</p>
  <Field id="invite-email" label={t('user.email')} error={errors.email}>
    <input
      id="invite-email"
      type="email"
      autocomplete="off"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={invite.email}
    />
  </Field>
  <Field id="invite-name" label={t('user.displayName')} error={errors.displayName}>
    <input
      id="invite-name"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={invite.displayName}
    />
  </Field>
  <Field id="invite-role" label={t('user.role')} error={errors.role}>
    <select
      id="invite-role"
      class="w-full rounded border border-gray-300 px-2 py-1.5"
      bind:value={invite.role}
    >
      {#each ROLES as role (role)}
        <option value={role}>{t(`role.${role}`)}</option>
      {/each}
    </select>
  </Field>
</FormDialog>
