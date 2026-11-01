<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import PrincipalPicker from '../lib/PrincipalPicker.svelte';
  import { Resource } from '../lib/resource.svelte';
  import { BASE, type Router } from '../lib/router.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import NotFound from './NotFound.svelte';

  type GroupDetail = components['schemas']['GroupDetail'];
  /** A member in the form; new ones come from the principal search without role details. */
  type Member = { id: number; name: string; note: string };

  let { router, params }: { router: Router; params: { id: string } } = $props();

  const id = $derived(idParam(params.id));
  const detail = new Resource<GroupDetail>();
  let form = $state<{ name: string; description: string; members: Member[] }>({
    name: '',
    description: '',
    members: [],
  });
  let problem = $state<Problem | null>(null);
  let message = $state('');
  let error = $state('');
  let confirmOpen = $state(false);

  const group = $derived(detail.value);
  const errors = $derived(fieldErrors(problem));

  $effect(() => {
    const current = id;
    if (current !== undefined) {
      void detail
        .load(() => api.GET('/api/v1/groups/{id}', { params: { path: { id: current } } }))
        .then(() => detail.value && fill(detail.value));
    }
  });

  function fill(value: GroupDetail) {
    form = {
      name: value.name,
      description: value.description ?? '',
      members: value.members.map((member) => ({
        id: member.id,
        name: member.displayName,
        note: member.active ? t(`role.${member.role}`) : t('user.inactive'),
      })),
    };
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (group === null) {
      return;
    }
    const outcome = await send(
      api.PUT('/api/v1/groups/{id}', {
        params: { path: { id: group.id }, header: { 'If-Match': ifMatch(group.version) } },
        body: {
          name: form.name.trim(),
          description: form.description.trim() || undefined,
          memberIds: form.members.map((member) => member.id),
        },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      message = '';
      error = problemMessage(outcome.problem);
      return;
    }
    problem = null;
    error = '';
    message = t('common.saved');
    detail.value = outcome.data;
    fill(outcome.data);
  }

  async function remove() {
    if (group === null) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/groups/{id}', {
        params: { path: { id: group.id }, header: { 'If-Match': ifMatch(group.version) } },
      }),
    );
    if (outcome.ok) {
      router.navigate(BASE + '/groups');
    } else {
      message = '';
      error = problemMessage(outcome.problem);
    }
  }
</script>

<p class="mb-2">
  <a href="{BASE}/groups" class="text-primary underline">{t('common.backToList')}</a>
</p>

{#if id === undefined}
  <NotFound />
{:else if detail.failed}
  <Alert message={t('error.notFound')} />
{:else if group}
  <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
    <h1 class="text-2xl font-semibold">{group.name}</h1>
    <button type="button" class="text-red-700 hover:underline" onclick={() => (confirmOpen = true)}
      >{t('common.delete')}</button
    >
  </div>

  <Alert kind="success" {message} />
  <Alert message={error} />

  <form class="max-w-2xl rounded border border-gray-200 bg-white p-4" onsubmit={save} novalidate>
    <Field id="group-name" label={t('group.name')} error={errors.name}>
      <input
        id="group-name"
        class="w-full rounded border border-gray-300 px-3 py-1.5"
        bind:value={form.name}
      />
    </Field>
    <Field id="group-description" label={t('group.description')} error={errors.description}>
      <textarea
        id="group-description"
        rows="3"
        class="w-full rounded border border-gray-300 px-3 py-1.5"
        bind:value={form.description}></textarea>
    </Field>

    <fieldset class="mb-4">
      <legend class="mb-1 font-medium">{t('group.members')}</legend>
      {#if errors.memberIds}
        <p class="mb-2 text-sm text-red-700">{t('group.members')} {errors.memberIds}</p>
      {/if}
      {#if form.members.length === 0}
        <p class="mb-2 text-sm text-gray-600">{t('group.noMembers')}</p>
      {:else}
        <ul class="mb-2 divide-y divide-gray-100 rounded border border-gray-200">
          {#each form.members as member (member.id)}
            <li class="flex items-center justify-between px-3 py-2">
              <span>
                {member.name}
                {#if member.note}<span class="text-sm text-gray-600">({member.note})</span>{/if}
              </span>
              <button
                type="button"
                class="text-red-700 hover:underline"
                aria-label={t('group.removeMember', { name: member.name })}
                onclick={() => (form.members = form.members.filter((m) => m.id !== member.id))}
                >{t('common.remove')}</button
              >
            </li>
          {/each}
        </ul>
      {/if}
      <PrincipalPicker
        label={t('group.addMember')}
        type="user"
        exclude={form.members.map((member) => ({ type: 'user', id: member.id }))}
        onselect={(principal) =>
          (form.members = [
            ...form.members,
            {
              id: principal.id,
              name: principal.name,
              note: principal.readOnly ? t('principal.member') : '',
            },
          ])}
      />
    </fieldset>

    <button type="submit" class="rounded bg-primary px-3 py-1.5 text-white"
      >{t('common.save')}</button
    >
  </form>
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}

<ConfirmDialog
  bind:open={confirmOpen}
  title={t('group.deleteConfirm', { name: group?.name ?? '' })}
  confirmLabel={t('common.delete')}
  onconfirm={remove}
/>
