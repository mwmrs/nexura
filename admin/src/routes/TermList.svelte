<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import { Resource } from '../lib/resource.svelte';
  import type { Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';

  type Term = components['schemas']['TermDetail'];
  type TermList = components['schemas']['TermList'];

  const SIZE = 20;
  const FIELDS = ['name', 'slug', 'description', 'parentId'];

  let { router, taxonomy }: { router: Router; taxonomy: 'category' | 'tag' } = $props();

  const q = $derived(router.query.get('q') ?? '');
  const pageNo = $derived(idParam(router.query.get('page')) ?? 1);
  const canWrite = $derived(session.me?.role === 'admin' || session.me?.role === 'editor');

  const list = new Resource<TermList>();
  // All categories for the parent selection and names (the API allows 100 per page).
  const parents = new Resource<TermList>();
  let reloads = $state(0);
  let message = $state('');
  let error = $state('');

  let formOpen = $state(false);
  let editing = $state<Term | null>(null);
  let form = $state({ name: '', slug: '', description: '', parentId: '' });
  let problem = $state<Problem | null>(null);
  let deleting = $state<Term | null>(null);
  let confirmOpen = $state(false);

  const errors = $derived(fieldErrors(problem));
  const general = $derived.by(() => {
    if (problem === null) {
      return '';
    }
    const other = problem.errors.find((e) => !FIELDS.includes(e.field));
    return other ? errors[other.field]! : problemMessage(problem);
  });
  const parentName = $derived(
    new Map((parents.value?.items ?? []).map((term) => [term.id, term.name])),
  );

  $effect(() => {
    const search = q;
    const current = pageNo;
    void reloads;
    void list.load(() =>
      api.GET('/api/v1/terms', {
        params: { query: { taxonomy, q: search || undefined, page: current, size: SIZE } },
      }),
    );
    if (taxonomy === 'category') {
      void parents.load(() =>
        api.GET('/api/v1/terms', { params: { query: { taxonomy, size: 100 } } }),
      );
    }
  });

  function open(term: Term | null) {
    editing = term;
    form = {
      name: term?.name ?? '',
      slug: term?.slug ?? '',
      description: term?.description ?? '',
      parentId: term?.parentId == null ? '' : String(term.parentId),
    };
    problem = null;
    formOpen = true;
  }

  async function save(): Promise<boolean> {
    const body = {
      taxonomy,
      name: form.name.trim(),
      slug: form.slug.trim() || undefined,
      description: form.description.trim() || undefined,
      parentId: taxonomy === 'category' ? idParam(form.parentId) : undefined,
    };
    const outcome = editing
      ? await send(
          api.PUT('/api/v1/terms/{id}', {
            params: { path: { id: editing.id }, header: { 'If-Match': ifMatch(editing.version) } },
            body,
          }),
        )
      : await send(api.POST('/api/v1/terms', { body }));
    if (!outcome.ok) {
      problem = outcome.problem;
      return false;
    }
    message = t('common.saved');
    error = '';
    reloads++;
    return true;
  }

  function askDelete(term: Term) {
    deleting = term;
    confirmOpen = true;
  }

  async function remove() {
    if (deleting === null) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/terms/{id}', {
        params: { path: { id: deleting.id }, header: { 'If-Match': ifMatch(deleting.version) } },
      }),
    );
    message = '';
    error = outcome.ok ? '' : problemMessage(outcome.problem);
    reloads++;
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">
    {t(taxonomy === 'category' ? 'term.categories' : 'term.tags')}
  </h1>
  {#if canWrite}
    <button
      type="button"
      class="rounded bg-primary px-3 py-1.5 text-white"
      onclick={() => open(null)}>{t('term.new')}</button
    >
  {/if}
</div>

<div class="mb-4">
  <SearchField value={q} onsearch={(value) => router.setQuery({ q: value }, { replace: true })} />
</div>

<Alert kind="success" {message} />
<Alert message={error} />

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <div class="overflow-x-auto rounded border border-gray-200 bg-white">
    <table class="w-full text-left">
      <thead class="border-b border-gray-200 bg-gray-50">
        <tr>
          <th scope="col" class="px-3 py-2">{t('term.name')}</th>
          <th scope="col" class="px-3 py-2">{t('term.slug')}</th>
          {#if taxonomy === 'category'}
            <th scope="col" class="px-3 py-2">{t('term.parent')}</th>
          {/if}
          <th scope="col" class="px-3 py-2">{t('term.posts')}</th>
          {#if canWrite}
            <th scope="col" class="px-3 py-2">{t('common.actions')}</th>
          {/if}
        </tr>
      </thead>
      <tbody>
        {#each list.value.items as term (term.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2 font-medium">{term.name}</td>
            <td class="px-3 py-2">{term.slug}</td>
            {#if taxonomy === 'category'}
              <td class="px-3 py-2">
                {term.parentId == null ? '' : (parentName.get(term.parentId) ?? '')}
              </td>
            {/if}
            <td class="px-3 py-2">{term.posts}</td>
            {#if canWrite}
              <td class="px-3 py-2 whitespace-nowrap">
                <button
                  type="button"
                  class="mr-3 text-primary hover:underline"
                  aria-label="{t('common.edit')}: {term.name}"
                  onclick={() => open(term)}>{t('common.edit')}</button
                >
                <button
                  type="button"
                  class="text-red-700 hover:underline"
                  aria-label="{t('common.delete')}: {term.name}"
                  onclick={() => askDelete(term)}>{t('common.delete')}</button
                >
              </td>
            {/if}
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
  bind:open={formOpen}
  title={editing ? t('term.editTitle', { name: editing.name }) : t('term.createTitle')}
  submitLabel={editing ? t('common.save') : t('common.create')}
  error={general}
  onsubmit={save}
>
  <Field id="term-name" label={t('term.name')} error={errors.name}>
    <input
      id="term-name"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      aria-invalid={errors.name ? true : undefined}
      bind:value={form.name}
    />
  </Field>
  <Field id="term-slug" label={t('term.slug')} error={errors.slug} hint={t('term.slugHint')}>
    <input
      id="term-slug"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      aria-invalid={errors.slug ? true : undefined}
      aria-describedby="term-slug-hint"
      bind:value={form.slug}
    />
  </Field>
  <Field id="term-description" label={t('term.description')} error={errors.description}>
    <textarea
      id="term-description"
      rows="3"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={form.description}></textarea>
  </Field>
  {#if taxonomy === 'category'}
    <Field id="term-parent" label={t('term.parent')} error={errors.parentId}>
      <select
        id="term-parent"
        class="w-full rounded border border-gray-300 px-2 py-1.5"
        bind:value={form.parentId}
      >
        <option value="">{t('term.noParent')}</option>
        {#each (parents.value?.items ?? []).filter((term) => term.id !== editing?.id) as term (term.id)}
          <option value={String(term.id)}>{term.name}</option>
        {/each}
      </select>
    </Field>
  {/if}
</FormDialog>

<ConfirmDialog
  bind:open={confirmOpen}
  title={deleting ? t('term.deleteConfirm', { name: deleting.name }) : ''}
  confirmLabel={t('common.delete')}
  onconfirm={remove}
/>
