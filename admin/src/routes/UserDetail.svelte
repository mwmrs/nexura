<script lang="ts">
  import { api } from '../lib/api/client';
  import {
    fieldErrors,
    ifMatch,
    problemMessage,
    ruleMessage,
    send,
    type Outcome,
    type Problem,
  } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { dateTime, idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import NotFound from './NotFound.svelte';
  import PrincipalPicker from '../lib/PrincipalPicker.svelte';
  import { Resource } from '../lib/resource.svelte';
  import { ROLES, type Role } from '../lib/roles';
  import { BASE, type Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import PhotoField from '../lib/media/PhotoField.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import UserApiTokens from './UserApiTokens.svelte';
  import UserBadges from './UserBadges.svelte';

  type UserDetail = components['schemas']['UserDetail'];
  type Principal = components['schemas']['Principal'];
  type Confirm = 'endSessions' | 'resetTotp' | 'delete';

  const FIELDS = ['username', 'email', 'displayName', 'slug', 'role', 'active', 'photoMediaId'];

  let { router, params }: { router: Router; params: { id: string } } = $props();

  const id = $derived(idParam(params.id));
  const detail = new Resource<UserDetail>();
  let form = $state({
    username: '',
    email: '',
    displayName: '',
    slug: '',
    role: 'contributor' as Role,
    active: true,
    photoMediaId: null as string | null,
  });
  let problem = $state<Problem | null>(null);
  let message = $state('');
  let error = $state('');
  let confirm = $state<Confirm | null>(null);
  let confirmOpen = $state(false);
  let reassignOpen = $state(false);
  let reassignTo = $state<Principal | null>(null);
  let reassignProblem = $state<Problem | null>(null);

  const user = $derived(detail.value?.user ?? null);
  const self = $derived(user !== null && user.id === session.me?.id);
  const errors = $derived(fieldErrors(problem));
  const locked = $derived(
    typeof user?.lockedUntil === 'string' && new Date(user.lockedUntil).getTime() > Date.now(),
  );

  $effect(() => {
    const current = id;
    if (current !== undefined) {
      void detail
        .load(() => api.GET('/api/v1/users/{id}', { params: { path: { id: current } } }))
        .then(() => detail.value && fill(detail.value));
    }
  });

  function fill(value: UserDetail) {
    const { username, email, displayName, slug, role, active } = value.user;
    form = {
      username,
      email,
      displayName,
      slug,
      role,
      active,
      photoMediaId: value.photoMediaId ?? null,
    };
  }

  function apply(outcome: Outcome<UserDetail>, done = t('user.done')): boolean {
    if (!outcome.ok) {
      // Rules that concern the whole account (e.g. "id") have no field to show them at.
      const other = outcome.problem.errors.find((e) => !FIELDS.includes(e.field));
      message = '';
      error = other ? ruleMessage(other.message) : problemMessage(outcome.problem);
      return false;
    }
    detail.value = outcome.data;
    message = done;
    error = '';
    return true;
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (user === null) {
      return;
    }
    const outcome = await send(
      api.PUT('/api/v1/users/{id}', {
        params: { path: { id: user.id }, header: { 'If-Match': ifMatch(user.version) } },
        body: {
          username: form.username.trim(),
          email: form.email.trim(),
          displayName: form.displayName.trim(),
          slug: form.slug.trim(),
          role: form.role,
          active: form.active,
          photoMediaId: form.photoMediaId ?? undefined,
        },
      }),
    );
    problem = outcome.ok ? null : outcome.problem;
    if (apply(outcome, t('common.saved')) && outcome.ok) {
      fill(outcome.data);
    }
  }

  async function resendInvitation() {
    if (user) {
      apply(
        await send(
          api.POST('/api/v1/users/{id}/invitation', { params: { path: { id: user.id } } }),
        ),
        t('user.invited'),
      );
    }
  }

  async function unlock() {
    if (user) {
      apply(
        await send(api.POST('/api/v1/users/{id}/unlock', { params: { path: { id: user.id } } })),
      );
    }
  }

  function ask(action: Confirm) {
    confirm = action;
    confirmOpen = true;
  }

  async function confirmed() {
    if (user === null) {
      return;
    }
    const path = { id: user.id };
    switch (confirm) {
      case 'endSessions':
        apply(await send(api.DELETE('/api/v1/users/{id}/sessions', { params: { path } })));
        break;
      case 'resetTotp':
        apply(await send(api.DELETE('/api/v1/users/{id}/totp', { params: { path } })));
        break;
      case 'delete': {
        const outcome = await remove(undefined);
        if (!outcome.ok && outcome.problem.errors.some((e) => e.field === 'reassignTo')) {
          reassignTo = null;
          reassignProblem = null;
          reassignOpen = true;
        } else if (!outcome.ok) {
          apply(outcome);
        }
        break;
      }
    }
  }

  async function remove(target: number | undefined): Promise<Outcome<unknown>> {
    const current = user!;
    const outcome = await send(
      api.DELETE('/api/v1/users/{id}', {
        params: {
          path: { id: current.id },
          header: { 'If-Match': ifMatch(current.version) },
          query: { reassignTo: target },
        },
      }),
    );
    if (outcome.ok) {
      router.navigate(BASE + '/users');
    }
    return outcome;
  }

  async function reassignAndDelete(): Promise<boolean> {
    const outcome = await remove(reassignTo?.id);
    reassignProblem = outcome.ok ? null : outcome.problem;
    return outcome.ok;
  }

  function confirmTitle(): string {
    const name = user?.displayName ?? '';
    switch (confirm) {
      case 'endSessions':
        return t('user.endSessionsConfirm', { name });
      case 'resetTotp':
        return t('user.resetTotpConfirm', { name });
      default:
        return t('user.deleteConfirm', { name });
    }
  }

  function confirmLabel(): string {
    switch (confirm) {
      case 'endSessions':
        return t('user.endSessions');
      case 'resetTotp':
        return t('user.resetTotp');
      default:
        return t('common.delete');
    }
  }
</script>

<p class="mb-2">
  <a href="{BASE}/users" class="text-primary underline">{t('common.backToList')}</a>
</p>

{#if id === undefined}
  <NotFound />
{:else if detail.failed}
  <Alert message={t('error.notFound')} />
{:else if user && detail.value}
  <div class="mb-4 flex flex-wrap items-center gap-3">
    <h1 class="text-2xl font-semibold">{user.displayName}</h1>
    <UserBadges {user} />
  </div>

  <Alert kind="success" {message} />
  <Alert message={error} />

  <div class="grid gap-6 lg:grid-cols-[1fr_20rem]">
    <form class="rounded border border-gray-200 bg-white p-4" onsubmit={save} novalidate>
      <Field id="user-username" label={t('user.username')} error={errors.username}>
        <input
          id="user-username"
          autocomplete="off"
          class="w-full rounded border border-gray-300 px-3 py-1.5"
          bind:value={form.username}
        />
      </Field>
      <Field id="user-email" label={t('user.email')} error={errors.email}>
        <input
          id="user-email"
          type="email"
          autocomplete="off"
          class="w-full rounded border border-gray-300 px-3 py-1.5"
          bind:value={form.email}
        />
      </Field>
      <Field id="user-name" label={t('user.displayName')} error={errors.displayName}>
        <input
          id="user-name"
          class="w-full rounded border border-gray-300 px-3 py-1.5"
          bind:value={form.displayName}
        />
      </Field>
      <Field id="user-slug" label={t('user.slug')} error={errors.slug}>
        <input
          id="user-slug"
          class="w-full rounded border border-gray-300 px-3 py-1.5"
          bind:value={form.slug}
        />
      </Field>
      <Field id="user-role" label={t('user.role')} error={errors.role}>
        <select
          id="user-role"
          class="w-full rounded border border-gray-300 px-2 py-1.5"
          disabled={self}
          bind:value={form.role}
        >
          {#each ROLES as role (role)}
            <option value={role}>{t(`role.${role}`)}</option>
          {/each}
        </select>
      </Field>
      <div class="mb-4">
        <label class="flex items-center gap-2">
          <input type="checkbox" disabled={self} bind:checked={form.active} />
          {t('user.active')}
        </label>
        {#if errors.active}
          <p class="mt-1 text-sm text-red-700">{errors.active}</p>
        {/if}
      </div>
      <button type="submit" class="rounded bg-primary px-3 py-1.5 text-white"
        >{t('common.save')}</button
      >
    </form>

    <aside class="space-y-4">
      {#if form.role !== 'member' || form.photoMediaId}
        <PhotoField
          bind:value={form.photoMediaId}
          error={errors.photoMediaId}
          hint={t('photo.hintAdmin')}
        />
      {/if}
      <section class="rounded border border-gray-200 bg-white p-4">
        <dl class="space-y-1 text-sm">
          <div>
            <dt class="inline font-medium">{t('user.created')}:</dt>
            <dd class="inline">{dateTime(user.createdAt)}</dd>
          </div>
          <div>
            <dt class="inline font-medium">{t('user.lastLogin')}:</dt>
            <dd class="inline">{dateTime(user.lastLoginAt) || t('common.never')}</dd>
          </div>
        </dl>
        <p class="mt-2 text-sm">
          {t('user.sessions', { count: String(detail.value.activeSessions) })}
        </p>
      </section>

      <section class="rounded border border-gray-200 bg-white p-4">
        <h2 class="mb-2 font-semibold">{t('user.groups')}</h2>
        {#if detail.value.groups.length === 0}
          <p class="text-sm text-gray-600">{t('user.noGroups')}</p>
        {:else}
          <ul class="space-y-1">
            {#each detail.value.groups as group (group.id)}
              <li>
                <a href="{BASE}/groups/{group.id}" class="text-primary hover:underline"
                  >{group.name}</a
                >
              </li>
            {/each}
          </ul>
        {/if}
      </section>

      <UserApiTokens userId={user.id} user={detail.value} />

      <section class="rounded border border-gray-200 bg-white p-4">
        <h2 class="mb-2 font-semibold">{t('user.actions')}</h2>
        <div class="flex flex-col items-start gap-2">
          {#if user.invitationPending && user.active}
            <button type="button" class="text-primary hover:underline" onclick={resendInvitation}
              >{t('user.resendInvitation')}</button
            >
          {/if}
          {#if locked}
            <button type="button" class="text-primary hover:underline" onclick={unlock}
              >{t('user.unlock')}</button
            >
          {/if}
          {#if detail.value.activeSessions > 0}
            <button
              type="button"
              class="text-primary hover:underline"
              onclick={() => ask('endSessions')}>{t('user.endSessions')}</button
            >
          {/if}
          {#if user.totpEnabled && !self}
            <button
              type="button"
              class="text-primary hover:underline"
              onclick={() => ask('resetTotp')}>{t('user.resetTotp')}</button
            >
          {/if}
          {#if !self}
            <button type="button" class="text-red-700 hover:underline" onclick={() => ask('delete')}
              >{t('common.delete')}</button
            >
          {/if}
        </div>
      </section>
    </aside>
  </div>
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}

<ConfirmDialog
  bind:open={confirmOpen}
  title={confirmTitle()}
  confirmLabel={confirmLabel()}
  onconfirm={confirmed}
/>

<FormDialog
  bind:open={reassignOpen}
  title={t('user.deleteConfirm', { name: user?.displayName ?? '' })}
  submitLabel={t('common.delete')}
  error={reassignProblem
    ? fieldErrors(reassignProblem).reassignTo
      ? t('user.reassign') + ' ' + fieldErrors(reassignProblem).reassignTo
      : problemMessage(reassignProblem)
    : ''}
  onsubmit={reassignAndDelete}
>
  <p class="mb-4">{t('user.reassignHint')}</p>
  <p class="mb-1 font-medium">{t('user.reassign')}</p>
  {#if reassignTo}
    <p class="mb-4 flex items-center gap-2">
      {reassignTo.name}
      <button type="button" class="text-primary underline" onclick={() => (reassignTo = null)}
        >{t('common.remove')}</button
      >
    </p>
  {:else}
    <div class="mb-4">
      <PrincipalPicker
        label={t('principal.search')}
        type="user"
        exclude={user ? [{ type: 'user', id: user.id }] : []}
        onselect={(principal) => (reassignTo = principal)}
      />
    </div>
  {/if}
</FormDialog>
