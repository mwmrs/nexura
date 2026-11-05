<script lang="ts">
  import { api } from '../api/client';
  import type { components } from '../api/schema';
  import { t } from '../i18n';
  import { kindKey } from './tree';

  type Target = components['schemas']['MenuTarget'] & { id: number };

  let {
    id,
    label,
    type,
    onselect,
  }: {
    id: string;
    label: string;
    /** Content searches posts and pages, terms categories and tags. */
    type: 'content' | 'term';
    onselect: (target: Target) => void;
  } = $props();

  let text = $state('');
  let results = $state<Target[] | null>(null);
  let timer: ReturnType<typeof setTimeout> | undefined;
  let latest = 0;

  async function search(value: string) {
    const call = ++latest;
    const q = value || undefined;
    let found: Target[];
    if (type === 'content') {
      const { data } = await api.GET('/api/v1/contents', { params: { query: { q, size: 10 } } });
      found = (data?.items ?? []).map((c) => ({
        id: c.id,
        title: c.title,
        kind: c.type,
        status: c.status,
        missing: false,
      }));
    } else {
      const { data } = await api.GET('/api/v1/terms', { params: { query: { q, size: 10 } } });
      found = (data?.items ?? []).map((term) => ({
        id: term.id,
        title: term.name,
        kind: term.taxonomy,
        missing: false,
      }));
    }
    if (call === latest) {
      results = found;
    }
  }

  function input(event: Event) {
    text = (event.currentTarget as HTMLInputElement).value;
    clearTimeout(timer);
    timer = setTimeout(() => search(text.trim()), 250);
  }

  function choose(target: Target) {
    onselect(target);
    text = '';
    results = null;
  }
</script>

<div
  class="relative"
  onfocusout={(event) => {
    if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
      results = null;
    }
  }}
>
  <input
    {id}
    type="search"
    autocomplete="off"
    aria-controls="{id}-results"
    placeholder={label}
    value={text}
    oninput={input}
    onfocus={() => results === null && search(text.trim())}
    onkeydown={(event) => event.key === 'Escape' && (results = null)}
    class="w-full rounded border border-gray-300 px-3 py-1.5"
  />
  {#if results !== null}
    <ul
      id="{id}-results"
      aria-label={label}
      class="absolute z-30 mt-1 max-h-64 w-full overflow-y-auto rounded border border-gray-200 bg-white shadow"
    >
      {#each results as target (`${target.kind}-${target.id}`)}
        <li>
          <button
            type="button"
            class="block w-full px-3 py-2 text-left hover:bg-gray-100"
            onclick={() => choose(target)}
            >{target.title}
            {#if kindKey(target.kind)}
              <span class="text-sm text-gray-600">({t(kindKey(target.kind)!)})</span>
            {/if}</button
          >
        </li>
      {:else}
        <li class="px-3 py-2 text-gray-600">{t('menu.noResults')}</li>
      {/each}
    </ul>
  {/if}
</div>
