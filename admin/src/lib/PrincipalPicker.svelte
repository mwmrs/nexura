<script lang="ts">
  import { api } from './api/client';
  import type { components } from './api/schema';
  import { t } from './i18n';

  type Principal = components['schemas']['Principal'];

  let {
    label,
    type,
    exclude = [],
    onselect,
  }: {
    label: string;
    type?: 'user' | 'group';
    /** Already chosen entries, left out of the results. */
    exclude?: { type: string; id: number }[];
    onselect: (principal: Principal) => void;
  } = $props();

  const id = $props.id();
  let text = $state('');
  let results = $state<Principal[] | null>(null);
  let timer: ReturnType<typeof setTimeout> | undefined;
  let latest = 0;

  async function search(value: string) {
    const call = ++latest;
    const { data } = await api.GET('/api/v1/principals', {
      params: { query: { q: value || undefined, type } },
    });
    if (call === latest) {
      results = (data ?? []).filter(
        (principal) => !exclude.some((e) => e.type === principal.type && e.id === principal.id),
      );
    }
  }

  function input(event: Event) {
    text = (event.currentTarget as HTMLInputElement).value;
    clearTimeout(timer);
    timer = setTimeout(() => search(text.trim()), 250);
  }

  function choose(principal: Principal) {
    onselect(principal);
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
    id="{id}-input"
    type="search"
    autocomplete="off"
    aria-label={label}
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
      {#each results as principal (principal.type + principal.id)}
        <li>
          <button
            type="button"
            class="block w-full px-3 py-2 text-left hover:bg-gray-100"
            onclick={() => choose(principal)}
            >{principal.name}{#if principal.readOnly}
              <span class="text-sm text-gray-600">({t('principal.member')})</span>{/if}</button
          >
        </li>
      {:else}
        <li class="px-3 py-2 text-gray-600">{t('principal.none')}</li>
      {/each}
    </ul>
  {/if}
</div>
