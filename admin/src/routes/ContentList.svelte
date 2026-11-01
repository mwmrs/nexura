<script lang="ts">
  import { onMount } from 'svelte';
  import { api } from '../lib/api/client';
  import { ifMatch, problemMessage, send, type Outcome } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { runBulk, type BulkResult } from '../lib/bulk';
  import { dateTime, idParam, oneOf } from '../lib/format';
  import { t } from '../lib/i18n';
  import type { MessageKey } from '../lib/i18n/de';
  import PrincipalPicker from '../lib/PrincipalPicker.svelte';
  import { Resource } from '../lib/resource.svelte';
  import { BASE, type Router } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Pagination from '../lib/ui/Pagination.svelte';
  import SearchField from '../lib/ui/SearchField.svelte';

  type Summary = components['schemas']['ContentSummary'];
  type Action = 'trash' | 'restore' | 'delete';

  const STATUSES = ['draft', 'pending', 'scheduled', 'published', 'trash'] as const;
  const VISIBILITIES = ['public', 'members', 'restricted'] as const;
  const SORTS = ['updatedAt', 'publishedAt', 'title'] as const;
  const DIRS = ['asc', 'desc'] as const;
  const SIZE = 20;
  const ACTION_LABELS: Record<Action, MessageKey> = {
    trash: 'content.trash',
    restore: 'content.restore',
    delete: 'content.deletePermanently',
  };

  let { router, type }: { router: Router; type: 'post' | 'page' } = $props();

  const filter = $derived.by(() => {
    const query = router.query;
    return {
      status: oneOf(query.get('status'), STATUSES),
      visibility: oneOf(query.get('visibility'), VISIBILITIES),
      author: idParam(query.get('author')),
      term: type === 'post' ? idParam(query.get('term')) : undefined,
      q: query.get('q') ?? '',
      sort: oneOf(query.get('sort'), SORTS) ?? 'updatedAt',
      dir: oneOf(query.get('dir'), DIRS) ?? 'desc',
      page: idParam(query.get('page')) ?? 1,
    };
  });

  const list = new Resource<components['schemas']['ContentList']>();
  const categories = new Resource<components['schemas']['TermList']>();
  let reloads = $state(0);
  let selected = $state<number[]>([]);
  let outcome = $state<BulkResult | null>(null);
  let error = $state('');
  let pending = $state<{ action: Action; items: Summary[] } | null>(null);
  let confirmOpen = $state(false);

  const base = $derived(BASE + (type === 'post' ? '/posts' : '/pages'));
  const items = $derived(list.value?.items ?? []);
  const chosen = $derived(items.filter((item) => selected.includes(item.id)));
  const isAdmin = $derived(session.me?.role === 'admin');
  const authorName = $derived(
    items.find((item) => item.authorId === filter.author)?.authorName ?? `#${filter.author}`,
  );

  $effect(() => {
    const current = filter;
    void reloads;
    selected = [];
    void list.load(() =>
      api.GET('/api/v1/contents', {
        params: {
          query: {
            type,
            status: current.status,
            visibility: current.visibility,
            author: current.author,
            term: current.term,
            q: current.q || undefined,
            sort: current.sort,
            dir: current.dir,
            page: current.page,
            size: SIZE,
          },
        },
      }),
    );
  });

  onMount(() => {
    if (type === 'post') {
      void categories.load(() =>
        api.GET('/api/v1/terms', { params: { query: { taxonomy: 'category', size: 100 } } }),
      );
    }
  });

  function allowed(action: Action, item: Summary): boolean {
    switch (action) {
      case 'trash':
        return item.status !== 'trash' && item.permissions.delete === true;
      case 'restore':
        return item.status === 'trash' && item.permissions.delete === true;
      case 'delete':
        return item.status === 'trash' && isAdmin;
    }
  }

  function actionsFor(rows: Summary[]): Action[] {
    const all: Action[] = ['trash', 'restore', 'delete'];
    return rows.length === 0
      ? []
      : all.filter((action) => rows.every((row) => allowed(action, row)));
  }

  function perform(action: Action, item: Summary): Promise<Outcome<unknown>> {
    const path = { id: item.id };
    const header = { 'If-Match': ifMatch(item.version) };
    switch (action) {
      case 'trash':
        return send(api.DELETE('/api/v1/contents/{id}', { params: { path, header } }));
      case 'restore':
        return send(api.POST('/api/v1/contents/{id}/restore', { params: { path, header } }));
      case 'delete':
        return send(
          api.DELETE('/api/v1/contents/{id}', {
            params: { path, header, query: { permanent: true } },
          }),
        );
    }
  }

  function ask(action: Action, rows: Summary[]) {
    pending = { action, items: rows };
    confirmOpen = true;
  }

  async function run() {
    if (pending === null) {
      return;
    }
    const { action, items: rows } = pending;
    error = '';
    outcome = null;
    if (rows.length === 1) {
      const result = await perform(action, rows[0]!);
      if (!result.ok) {
        error = problemMessage(result.problem);
      }
    } else {
      outcome = await runBulk(rows, title, (row) => perform(action, row));
    }
    reloads++;
  }

  function title(item: Summary): string {
    return item.title || t('content.untitled');
  }

  function confirmTitle(): string {
    if (pending === null) {
      return '';
    }
    const { action, items: rows } = pending;
    if (rows.length > 1) {
      return t('content.bulkConfirm', {
        action: t(ACTION_LABELS[action]),
        count: String(rows.length),
      });
    }
    const name = title(rows[0]!);
    return action === 'delete'
      ? t('content.deleteConfirm', { name })
      : action === 'trash'
        ? t('content.trashConfirm', { name })
        : t(ACTION_LABELS[action]) + ': ' + name;
  }

  function toggleAll(event: Event) {
    selected = (event.currentTarget as HTMLInputElement).checked
      ? items.map((item) => item.id)
      : [];
  }

  function toggle(id: number, on: boolean) {
    selected = on ? [...selected, id] : selected.filter((other) => other !== id);
  }

  function sortBy(column: (typeof SORTS)[number]) {
    const dir = filter.sort === column && filter.dir === 'desc' ? 'asc' : 'desc';
    router.setQuery({ sort: column, dir });
  }

  function ariaSort(column: (typeof SORTS)[number]) {
    if (filter.sort !== column) {
      return undefined;
    }
    return filter.dir === 'asc' ? 'ascending' : 'descending';
  }

  function select(name: string) {
    return (event: Event) =>
      router.setQuery({ [name]: (event.currentTarget as HTMLSelectElement).value });
  }
</script>

{#snippet sortHeader(column: (typeof SORTS)[number], label: string)}
  <th scope="col" class="px-3 py-2" aria-sort={ariaSort(column)}>
    <button
      type="button"
      class="font-semibold hover:underline"
      aria-label={t('content.sortBy', { column: label })}
      onclick={() => sortBy(column)}
      >{label}{#if filter.sort === column}{filter.dir === 'asc' ? ' ↑' : ' ↓'}{/if}</button
    >
  </th>
{/snippet}

<div class="mb-4 flex flex-wrap items-center gap-3">
  <h1 class="text-2xl font-semibold">
    {t(type === 'post' ? 'content.posts' : 'content.pages')}
  </h1>
  <a href="{base}/new" class="rounded bg-primary px-3 py-1.5 text-white"
    >{t(type === 'post' ? 'content.newPost' : 'content.newPage')}</a
  >
</div>

<div class="mb-4 flex flex-wrap items-center gap-3">
  <SearchField value={filter.q} onsearch={(q) => router.setQuery({ q }, { replace: true })} />
  <select
    aria-label={t('content.status')}
    class="rounded border border-gray-300 px-2 py-1.5"
    value={filter.status ?? ''}
    onchange={select('status')}
  >
    <option value="">{t('content.status')}: {t('common.all')}</option>
    {#each STATUSES as status (status)}
      <option value={status}>{t(`status.${status}`)}</option>
    {/each}
  </select>
  <select
    aria-label={t('content.visibility')}
    class="rounded border border-gray-300 px-2 py-1.5"
    value={filter.visibility ?? ''}
    onchange={select('visibility')}
  >
    <option value="">{t('content.visibility')}: {t('common.all')}</option>
    {#each VISIBILITIES as visibility (visibility)}
      <option value={visibility}>{t(`visibility.${visibility}`)}</option>
    {/each}
  </select>
  {#if type === 'post'}
    <select
      aria-label={t('content.category')}
      class="rounded border border-gray-300 px-2 py-1.5"
      value={filter.term === undefined ? '' : String(filter.term)}
      onchange={select('term')}
    >
      <option value="">{t('content.category')}: {t('common.all')}</option>
      {#each categories.value?.items ?? [] as category (category.id)}
        <option value={String(category.id)}>{category.name}</option>
      {/each}
    </select>
  {/if}
  {#if filter.author !== undefined}
    <span class="flex items-center gap-1 rounded bg-gray-200 px-2 py-1">
      {t('content.authorFilter', { name: authorName })}
      <button
        type="button"
        class="px-1"
        aria-label={t('content.removeAuthor')}
        onclick={() => router.setQuery({ author: null })}>×</button
      >
    </span>
  {:else}
    <div class="w-56">
      <PrincipalPicker
        label={t('content.author')}
        type="user"
        onselect={(principal) => router.setQuery({ author: String(principal.id) })}
      />
    </div>
  {/if}
</div>

<Alert message={error} />
{#if outcome}
  <Alert kind="success" message={t('content.bulkDone', { count: String(outcome.done) })} />
  {#if outcome.failed.length > 0}
    <div role="alert" class="mb-4 rounded border border-red-300 bg-red-50 px-3 py-2 text-red-800">
      <p>{t('content.bulkFailed')}</p>
      <ul class="list-disc pl-5">
        {#each outcome.failed as failure, i (i)}
          <li>{failure.name}: {failure.reason}</li>
        {/each}
      </ul>
    </div>
  {/if}
{/if}

{#if chosen.length > 0}
  <div class="mb-3 flex flex-wrap items-center gap-2" role="group" aria-label={t('common.actions')}>
    <span>{t('content.bulkLabel', { count: String(chosen.length) })}</span>
    {#each actionsFor(chosen) as action (action)}
      <button
        type="button"
        class="rounded border border-gray-300 bg-white px-3 py-1 hover:bg-gray-100"
        onclick={() => ask(action, chosen)}>{t(ACTION_LABELS[action])}</button
      >
    {/each}
  </div>
{/if}

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  <div class="overflow-x-auto rounded border border-gray-200 bg-white">
    <table class="w-full text-left">
      <thead class="border-b border-gray-200 bg-gray-50">
        <tr>
          <th scope="col" class="w-8 px-3 py-2">
            <input
              type="checkbox"
              aria-label={t('common.selectAll')}
              checked={items.length > 0 && chosen.length === items.length}
              onchange={toggleAll}
            />
          </th>
          {@render sortHeader('title', t('content.title'))}
          <th scope="col" class="px-3 py-2">{t('content.status')}</th>
          <th scope="col" class="px-3 py-2">{t('content.visibility')}</th>
          <th scope="col" class="px-3 py-2">{t('content.author')}</th>
          {@render sortHeader('publishedAt', t('content.published'))}
          {@render sortHeader('updatedAt', t('content.updated'))}
          <th scope="col" class="px-3 py-2">{t('common.actions')}</th>
        </tr>
      </thead>
      <tbody>
        {#each items as item (item.id)}
          <tr class="border-b border-gray-100 last:border-0">
            <td class="px-3 py-2">
              <input
                type="checkbox"
                aria-label={t('common.selectRow', { name: title(item) })}
                checked={selected.includes(item.id)}
                onchange={(event) => toggle(item.id, event.currentTarget.checked)}
              />
            </td>
            <td class="px-3 py-2 font-medium">
              <a href="{base}/{item.id}" class="text-primary hover:underline">{title(item)}</a>
            </td>
            <td class="px-3 py-2">{t(`status.${item.status}`)}</td>
            <td class="px-3 py-2">{t(`visibility.${item.visibility}`)}</td>
            <td class="px-3 py-2">
              <a
                href={router.hrefWith({ author: String(item.authorId) })}
                class="text-primary hover:underline">{item.authorName}</a
              >
            </td>
            <td class="px-3 py-2 whitespace-nowrap">{dateTime(item.publishedAt)}</td>
            <td class="px-3 py-2 whitespace-nowrap">{dateTime(item.updatedAt)}</td>
            <td class="px-3 py-2 whitespace-nowrap">
              {#each actionsFor([item]) as action (action)}
                <button
                  type="button"
                  class="mr-3 hover:underline {action === 'restore'
                    ? 'text-primary'
                    : 'text-red-700'}"
                  aria-label="{t(ACTION_LABELS[action])}: {title(item)}"
                  onclick={() => ask(action, [item])}>{t(ACTION_LABELS[action])}</button
                >
              {/each}
            </td>
          </tr>
        {:else}
          <tr
            ><td colspan="8" class="px-3 py-6 text-center text-gray-600">{t('common.empty')}</td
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

<ConfirmDialog
  bind:open={confirmOpen}
  title={confirmTitle()}
  confirmLabel={pending ? t(ACTION_LABELS[pending.action]) : ''}
  onconfirm={run}
/>
