<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import { Resource } from '../lib/resource.svelte';
  import type { Router } from '../lib/router.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';

  type Redirect = components['schemas']['RedirectDetail'];
  type RedirectList = components['schemas']['RedirectList'];

  const SIZE = 20;
  const FIELDS = ['sourcePath', 'targetPath', 'statusCode'];
  const STATUS_CODES = [301, 302, 410] as const;

  let { router }: { router: Router } = $props();

  const q = $derived(router.query.get('q') ?? '');
  const pageNo = $derived(idParam(router.query.get('page')) ?? 1);

  const list = new Resource<RedirectList>();
  let reloads = $state(0);
  let message = $state('');
  let error = $state('');

  let formOpen = $state(false);
  let editing = $state<Redirect | null>(null);
  let form = $state({ sourcePath: '', targetPath: '', statusCode: '301' });
  let problem = $state<Problem | null>(null);
  let deleting = $state<Redirect | null>(null);
  let confirmOpen = $state(false);

  const errors = $derived(fieldErrors(problem));
  const general = $derived.by(() => {
    if (problem === null) {
      return '';
    }
    const other = problem.errors.find((e) => !FIELDS.includes(e.field));
    return other ? errors[other.field]! : problemMessage(problem);
  });
  const gone = $derived(form.statusCode === '410');
  // Redirects to content (from the import) keep it; only source and status can be changed.
  const contentId = $derived(gone ? undefined : (editing?.contentId ?? undefined));

  $effect(() => {
    const search = q;
    const current = pageNo;
    void reloads;
    void list.load(() =>
      api.GET('/api/v1/redirects', {
        params: { query: { q: search || undefined, page: current, size: SIZE } },
      }),
    );
  });

  function open(redirect: Redirect | null) {
    editing = redirect;
    form = {
      sourcePath: redirect?.sourcePath ?? '',
      targetPath: redirect?.targetPath ?? '',
      statusCode: String(redirect?.statusCode ?? 301),
    };
    problem = null;
    formOpen = true;
  }

  async function save(): Promise<boolean> {
    const body = {
      sourcePath: form.sourcePath.trim(),
      targetPath:
        gone || contentId !== undefined ? undefined : form.targetPath.trim() || undefined,
      contentId,
      statusCode: Number(form.statusCode),
    };
    const outcome = editing
      ? await send(
          api.PUT('/api/v1/redirects/{id}', {
            params: { path: { id: editing.id }, header: { 'If-Match': ifMatch(editing.version) } },
            body,
          }),
        )
      : await send(api.POST('/api/v1/redirects', { body }));
    if (!outcome.ok) {
      problem = outcome.problem;
      return false;
    }
    message = t('common.saved');
    error = '';
    reloads++;
    return true;
  }

  function askDelete(redirect: Redirect) {
    deleting = redirect;
    confirmOpen = true;
  }

  async function remove() {
    if (deleting === null) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/redirects/{id}', {
        params: { path: { id: deleting.id }, header: { 'If-Match': ifMatch(deleting.version) } },
      }),
    );
    message = '';
    error = outcome.ok ? '' : problemMessage(outcome.problem);
    reloads++;
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('redirect.title')}</h1>
  <button type="button" class="rounded bg-primary px-3 py-1.5 text-white" onclick={() => open(null)}
    >{t('redirect.new')}</button
  >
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
          <th scope="col" class="px-3 py-2">{t('redirect.source')}</th>
          <th scope="col" class="px-3 py-2">{t('redirect.target')}</th>
          <th scope="col" class="px-3 py-2">{t('redirect.status')}</th>
          <th scope="col" class="px-3 py-2">{t('redirect.hits')}</th>
          <th scope="col" class="px-3 py-2">{t('common.actions')}</th>
        </tr>
      </thead>
      <tbody>
        {#each list.value.items as redirect (redirect.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2 font-medium break-all">{redirect.sourcePath}</td>
            <td class="px-3 py-2 break-all">
              {#if redirect.contentId}
                {t('redirect.content', { title: redirect.contentTitle ?? '' })}
                {#if redirect.targetPath}
                  <span class="block text-sm text-gray-600">{redirect.targetPath}</span>
                {/if}
              {:else}
                {redirect.targetPath ?? t('redirect.gone')}
              {/if}
            </td>
            <td class="px-3 py-2">{redirect.statusCode}</td>
            <td class="px-3 py-2">{redirect.hits}</td>
            <td class="px-3 py-2 whitespace-nowrap">
              <button
                type="button"
                class="mr-3 text-primary hover:underline"
                aria-label="{t('common.edit')}: {redirect.sourcePath}"
                onclick={() => open(redirect)}>{t('common.edit')}</button
              >
              <button
                type="button"
                class="text-red-700 hover:underline"
                aria-label="{t('common.delete')}: {redirect.sourcePath}"
                onclick={() => askDelete(redirect)}>{t('common.delete')}</button
              >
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
  bind:open={formOpen}
  title={editing
    ? t('redirect.editTitle', { source: editing.sourcePath })
    : t('redirect.createTitle')}
  submitLabel={editing ? t('common.save') : t('common.create')}
  error={general}
  onsubmit={save}
>
  <Field
    id="redirect-source"
    label={t('redirect.source')}
    error={errors.sourcePath}
    hint={t('redirect.sourceHint')}
  >
    <input
      id="redirect-source"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      aria-invalid={errors.sourcePath ? true : undefined}
      aria-describedby="redirect-source-hint"
      bind:value={form.sourcePath}
    />
  </Field>
  <Field id="redirect-status" label={t('redirect.status')} error={errors.statusCode}>
    <select
      id="redirect-status"
      class="w-full rounded border border-gray-300 px-2 py-1.5"
      bind:value={form.statusCode}
    >
      {#each STATUS_CODES as code (code)}
        <option value={String(code)}>{t(`redirect.status.${code}`)}</option>
      {/each}
    </select>
  </Field>
  {#if contentId !== undefined}
    <Field
      id="redirect-content"
      label={t('redirect.target')}
      error={errors.targetPath}
      hint={t('redirect.contentHint')}
    >
      <input
        id="redirect-content"
        class="w-full rounded border border-gray-300 bg-gray-50 px-3 py-1.5"
        aria-describedby="redirect-content-hint"
        readonly
        value={editing?.contentTitle ?? ''}
      />
    </Field>
  {:else if !gone}
    <Field
      id="redirect-target"
      label={t('redirect.target')}
      error={errors.targetPath}
      hint={t('redirect.targetHint')}
    >
      <input
        id="redirect-target"
        class="w-full rounded border border-gray-300 px-3 py-1.5"
        aria-invalid={errors.targetPath ? true : undefined}
        aria-describedby="redirect-target-hint"
        bind:value={form.targetPath}
      />
    </Field>
  {/if}
</FormDialog>

<ConfirmDialog
  bind:open={confirmOpen}
  title={deleting ? t('redirect.deleteConfirm', { source: deleting.sourcePath }) : ''}
  confirmLabel={t('common.delete')}
  onconfirm={remove}
/>
