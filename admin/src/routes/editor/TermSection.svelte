<script lang="ts">
  import { onMount } from 'svelte';
  import { api } from '../../lib/api/client';
  import { problemMessage, send } from '../../lib/api/problem';
  import type { components } from '../../lib/api/schema';
  import { t } from '../../lib/i18n';

  // Categories (as a tree of checkboxes) and tags (chosen by name) of a post. Only admins and
  // editors may create new tags; the server checks again.

  type Term = components['schemas']['TermDetail'];

  let {
    termIds = $bindable(),
    canCreate,
    disabled,
    error = '',
  }: { termIds: number[]; canCreate: boolean; disabled: boolean; error?: string } = $props();

  let categories = $state<Term[]>([]);
  let known = $state<Record<number, Term>>({});
  let text = $state('');
  let suggestions = $state<Term[]>([]);
  let message = $state('');
  let timer: ReturnType<typeof setTimeout> | undefined;
  let latest = 0;

  const tags = $derived(
    termIds.map((id) => known[id]).filter((term): term is Term => term?.taxonomy === 'tag'),
  );

  /** Categories in tree order, each with its depth. */
  const tree = $derived.by(() => {
    const result: { term: Term; depth: number }[] = [];
    const visit = (parent: number | undefined, depth: number) => {
      for (const term of categories.filter((c) => c.parentId === parent)) {
        result.push({ term, depth });
        visit(term.id, depth + 1);
      }
    };
    visit(undefined, 0);
    // Categories whose parent is not in the list (more than one page) still show up.
    for (const term of categories) {
      if (!result.some((entry) => entry.term.id === term.id)) {
        result.push({ term, depth: 0 });
      }
    }
    return result;
  });

  onMount(async () => {
    const { data } = await api.GET('/api/v1/terms', {
      params: { query: { taxonomy: 'category', size: 100 } },
    });
    categories = data?.items ?? [];
    const map: Record<number, Term> = {};
    for (const term of categories) {
      map[term.id] = term;
    }
    // Tags are looked up one by one; a post has few of them.
    const missing = termIds.filter((id) => map[id] === undefined);
    const loaded = await Promise.all(
      missing.map((id) => api.GET('/api/v1/terms/{id}', { params: { path: { id } } })),
    );
    for (const { data: term } of loaded) {
      if (term) {
        map[term.id] = term;
      }
    }
    known = map;
  });

  function toggle(id: number, on: boolean) {
    termIds = on ? [...termIds, id] : termIds.filter((other) => other !== id);
  }

  function addTag(term: Term) {
    known[term.id] = term;
    if (!termIds.includes(term.id)) {
      termIds = [...termIds, term.id];
    }
    text = '';
    suggestions = [];
    message = '';
  }

  async function search(value: string) {
    const call = ++latest;
    if (value === '') {
      suggestions = [];
      return;
    }
    const { data } = await api.GET('/api/v1/terms', {
      params: { query: { taxonomy: 'tag', q: value, size: 10 } },
    });
    if (call === latest) {
      suggestions = (data?.items ?? []).filter((term) => !termIds.includes(term.id));
    }
  }

  function input(event: Event) {
    text = (event.currentTarget as HTMLInputElement).value;
    clearTimeout(timer);
    timer = setTimeout(() => search(text.trim()), 250);
  }

  async function enter(event: KeyboardEvent) {
    if (event.key !== 'Enter') {
      return;
    }
    event.preventDefault();
    const name = text.trim();
    if (name === '') {
      return;
    }
    const { data } = await api.GET('/api/v1/terms', {
      params: { query: { taxonomy: 'tag', q: name, size: 10 } },
    });
    const existing = data?.items.find((term) => term.name.toLowerCase() === name.toLowerCase());
    if (existing) {
      addTag(existing);
    } else if (canCreate) {
      const outcome = await send(api.POST('/api/v1/terms', { body: { taxonomy: 'tag', name } }));
      if (outcome.ok) {
        addTag(outcome.data);
      } else {
        message = problemMessage(outcome.problem);
      }
    } else {
      message = t('terms.tagUnknown');
    }
  }
</script>

<fieldset class="mb-4" {disabled}>
  <legend class="mb-1 font-medium">{t('term.categories')}</legend>
  {#if tree.length === 0}
    <p class="text-sm text-gray-600">{t('terms.noCategories')}</p>
  {:else}
    <ul class="max-h-48 space-y-1 overflow-y-auto">
      {#each tree as { term, depth } (term.id)}
        <li class:pl-4={depth === 1} class:pl-8={depth >= 2}>
          <label class="flex items-center gap-2">
            <input
              type="checkbox"
              checked={termIds.includes(term.id)}
              onchange={(event) => toggle(term.id, event.currentTarget.checked)}
            />
            {term.name}
          </label>
        </li>
      {/each}
    </ul>
  {/if}
</fieldset>

<fieldset {disabled}>
  <legend class="mb-1 font-medium">{t('term.tags')}</legend>
  {#if tags.length > 0}
    <ul class="mb-2 flex flex-wrap gap-1">
      {#each tags as tag (tag.id)}
        <li class="flex items-center gap-1 rounded bg-gray-200 px-2 py-0.5 text-sm">
          {tag.name}
          <button
            type="button"
            class="px-1"
            aria-label={t('group.removeMember', { name: tag.name })}
            onclick={() => toggle(tag.id, false)}>×</button
          >
        </li>
      {/each}
    </ul>
  {/if}
  <input
    type="search"
    autocomplete="off"
    aria-label={t('terms.addTag')}
    placeholder={t(canCreate ? 'terms.addOrCreateTag' : 'terms.addTag')}
    class="w-full rounded border border-gray-300 px-3 py-1.5"
    value={text}
    oninput={input}
    onkeydown={enter}
  />
  {#if suggestions.length > 0}
    <ul class="mt-1 rounded border border-gray-200 bg-white">
      {#each suggestions as term (term.id)}
        <li>
          <button
            type="button"
            class="block w-full px-3 py-1.5 text-left hover:bg-gray-100"
            onclick={() => addTag(term)}>{term.name}</button
          >
        </li>
      {/each}
    </ul>
  {/if}
  {#if message}
    <p class="mt-1 text-sm text-red-700">{message}</p>
  {/if}
  {#if error}
    <p class="mt-1 text-sm text-red-700">{error}</p>
  {/if}
</fieldset>
