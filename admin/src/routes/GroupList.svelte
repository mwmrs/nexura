<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import { Resource } from '../lib/resource.svelte';
  import { BASE, type Router } from '../lib/router.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';

  const SIZE = 20;

  let { router }: { router: Router } = $props();

  const q = $derived(router.query.get('q') ?? '');
  const pageNo = $derived(idParam(router.query.get('page')) ?? 1);
  const list = new Resource<components['schemas']['GroupList']>();
  let createOpen = $state(false);
  let form = $state({ name: '', description: '' });
  let problem = $state<Problem | null>(null);
  const errors = $derived(fieldErrors(problem));

  $effect(() => {
    const search = q;
    const current = pageNo;
    void list.load(() =>
      api.GET('/api/v1/groups', {
        params: { query: { q: search || undefined, page: current, size: SIZE } },
      }),
    );
  });

  function openCreate() {
    form = { name: '', description: '' };
    problem = null;
    createOpen = true;
  }

  async function create(): Promise<boolean> {
    const outcome = await send(
      api.POST('/api/v1/groups', {
        body: {
          name: form.name.trim(),
          description: form.description.trim() || undefined,
          memberIds: [],
        },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      return false;
    }
    router.navigate(`${BASE}/groups/${outcome.data.id}`);
    return true;
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('group.title')}</h1>
  <button type="button" class="rounded bg-primary px-3 py-1.5 text-white" onclick={openCreate}
    >{t('group.new')}</button
  >
</div>

<div class="mb-4">
  <SearchField value={q} onsearch={(value) => router.setQuery({ q: value }, { replace: true })} />
</div>

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <div class="overflow-x-auto rounded border border-gray-200 bg-white">
    <table class="w-full text-left">
      <thead class="border-b border-gray-200 bg-gray-50">
        <tr>
          <th scope="col" class="px-3 py-2">{t('group.name')}</th>
          <th scope="col" class="px-3 py-2">{t('group.description')}</th>
          <th scope="col" class="px-3 py-2">{t('group.memberCount')}</th>
        </tr>
      </thead>
      <tbody>
        {#each list.value.items as group (group.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2">
              <a href="{BASE}/groups/{group.id}" class="font-medium text-primary hover:underline"
                >{group.name}</a
              >
            </td>
            <td class="px-3 py-2">{group.description ?? ''}</td>
            <td class="px-3 py-2">{group.members}</td>
          </tr>
        {:else}
          <tr
            ><td colspan="3" class="px-3 py-6 text-center text-gray-600">{t('common.empty')}</td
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
  bind:open={createOpen}
  title={t('group.createTitle')}
  submitLabel={t('common.create')}
  error={problem && !errors.name && !errors.description ? problemMessage(problem) : ''}
  onsubmit={create}
>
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
</FormDialog>
