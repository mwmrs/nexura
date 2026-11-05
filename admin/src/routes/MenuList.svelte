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

  const SIZE = 20;

  let { router }: { router: Router } = $props();

  const pageNo = $derived(idParam(router.query.get('page')) ?? 1);
  const list = new Resource<components['schemas']['MenuList']>();
  const theme = new Resource<components['schemas']['ActiveTheme']>();
  let createOpen = $state(false);
  let form = $state({ name: '', location: '' });
  let problem = $state<Problem | null>(null);
  const errors = $derived(fieldErrors(problem));
  const locationLabel = $derived(
    new Map((theme.value?.menuLocations ?? []).map((location) => [location.name, location.label])),
  );

  $effect(() => {
    const current = pageNo;
    void list.load(() =>
      api.GET('/api/v1/menus', { params: { query: { page: current, size: SIZE } } }),
    );
  });

  $effect(() => {
    void theme.load(() => api.GET('/api/v1/themes/active'));
  });

  function openCreate() {
    form = { name: '', location: '' };
    problem = null;
    createOpen = true;
  }

  async function create(): Promise<boolean> {
    const outcome = await send(
      api.POST('/api/v1/menus', {
        body: { name: form.name.trim(), location: form.location || undefined, items: [] },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      return false;
    }
    router.navigate(`${BASE}/menus/${outcome.data.id}`);
    return true;
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('menu.title')}</h1>
  <button type="button" class="rounded bg-primary px-3 py-1.5 text-white" onclick={openCreate}
    >{t('menu.new')}</button
  >
</div>

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <div class="overflow-x-auto rounded border border-gray-200 bg-white">
    <table class="w-full text-left">
      <thead class="border-b border-gray-200 bg-gray-50">
        <tr>
          <th scope="col" class="px-3 py-2">{t('menu.name')}</th>
          <th scope="col" class="px-3 py-2">{t('menu.location')}</th>
          <th scope="col" class="px-3 py-2">{t('menu.itemCount')}</th>
        </tr>
      </thead>
      <tbody>
        {#each list.value.items as menu (menu.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2">
              <a href="{BASE}/menus/{menu.id}" class="font-medium text-primary hover:underline"
                >{menu.name}</a
              >
            </td>
            <td class="px-3 py-2">
              {menu.location ? (locationLabel.get(menu.location) ?? menu.location) : ''}
            </td>
            <td class="px-3 py-2">{menu.items}</td>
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
  title={t('menu.createTitle')}
  submitLabel={t('common.create')}
  error={problem && !errors.name && !errors.location ? problemMessage(problem) : ''}
  onsubmit={create}
>
  <Field id="menu-name" label={t('menu.name')} error={errors.name}>
    <input
      id="menu-name"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={form.name}
    />
  </Field>
  <Field
    id="menu-location"
    label={t('menu.location')}
    error={errors.location}
    hint={t('menu.locationHint')}
  >
    <select
      id="menu-location"
      class="w-full rounded border border-gray-300 px-2 py-1.5"
      aria-describedby="menu-location-hint"
      bind:value={form.location}
    >
      <option value="">{t('menu.noLocation')}</option>
      {#each theme.value?.menuLocations ?? [] as location (location.name)}
        <option value={location.name}>{location.label}</option>
      {/each}
    </select>
  </Field>
</FormDialog>
