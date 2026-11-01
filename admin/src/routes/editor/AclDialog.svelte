<script lang="ts">
  import { api } from '../../lib/api/client';
  import { ifMatch, problemMessage, send, versionOf } from '../../lib/api/problem';
  import type { components } from '../../lib/api/schema';
  import { t } from '../../lib/i18n';
  import PrincipalPicker from '../../lib/PrincipalPicker.svelte';
  import FormDialog from '../../lib/ui/FormDialog.svelte';

  // Users and groups with read, write or delete access (SPEC §6.2). The ACL is saved on its
  // own and raises the content version, which goes back to the editor via `onversion`.

  type Permission = components['schemas']['AclPermission'];
  interface Entry {
    principalType: 'user' | 'group';
    principalId: number;
    name: string;
    permission: Permission;
    /** Users with the role member only get read access. */
    readOnly: boolean;
  }

  const PERMISSIONS: Permission[] = ['read', 'write', 'delete'];

  let {
    open = $bindable(false),
    contentId,
    version,
    inherited,
    onversion,
  }: {
    open?: boolean;
    contentId: number;
    version: number;
    /** The page takes over its parent's access; its own entries apply once that ends. */
    inherited: boolean;
    onversion: (version: number) => void;
  } = $props();

  let entries = $state<Entry[]>([]);
  let error = $state('');
  let loaded = $state(false);

  $effect(() => {
    if (open) {
      void load();
    }
  });

  async function load() {
    loaded = false;
    error = '';
    const { data, response } = await api.GET('/api/v1/contents/{id}/acl', {
      params: { path: { id: contentId } },
    });
    if (!response.ok || !data) {
      error = t('common.loadFailed');
      return;
    }
    entries = data.map((grant) => ({
      principalType: grant.principalType,
      principalId: grant.principalId,
      name: grant.name,
      permission: grant.permission,
      readOnly: false,
    }));
    loaded = true;
  }

  function add(principal: components['schemas']['Principal']) {
    entries = [
      ...entries,
      {
        principalType: principal.type,
        principalId: principal.id,
        name: principal.name,
        permission: 'read',
        readOnly: principal.readOnly,
      },
    ];
  }

  async function submit(): Promise<boolean> {
    if (!loaded) {
      return false;
    }
    const outcome = await send(
      api.PUT('/api/v1/contents/{id}/acl', {
        params: { path: { id: contentId }, header: { 'If-Match': ifMatch(version) } },
        body: entries.map(({ principalType, principalId, permission }) => ({
          principalType,
          principalId,
          permission,
        })),
      }),
    );
    if (!outcome.ok) {
      error = problemMessage(outcome.problem);
      return false;
    }
    const next = versionOf(outcome.response);
    if (next !== null) {
      onversion(next);
    }
    return true;
  }
</script>

<FormDialog bind:open title={t('acl.title')} {error} onsubmit={submit}>
  {#if inherited}
    <p class="mb-4 rounded bg-gray-100 px-3 py-2 text-sm">{t('acl.inherited')}</p>
  {/if}
  <p class="mb-4 text-sm text-gray-600">{t('acl.hint')}</p>
  {#if loaded}
    {#if entries.length === 0}
      <p class="mb-4 text-gray-600">{t('acl.empty')}</p>
    {:else}
      <ul class="mb-4 space-y-2">
        {#each entries as entry, i (entry.principalType + entry.principalId)}
          <li class="flex flex-wrap items-center gap-2">
            <span class="grow"
              >{entry.name}
              <span class="text-sm text-gray-600"
                >({t(entry.principalType === 'group' ? 'acl.group' : 'acl.user')})</span
              ></span
            >
            <select
              aria-label={t('acl.permissionFor', { name: entry.name })}
              class="rounded border border-gray-300 px-2 py-1"
              disabled={entry.readOnly}
              bind:value={entries[i]!.permission}
            >
              {#each PERMISSIONS as permission (permission)}
                <option value={permission}>{t(`acl.${permission}`)}</option>
              {/each}
            </select>
            <button
              type="button"
              class="text-red-700 hover:underline"
              aria-label={t('group.removeMember', { name: entry.name })}
              onclick={() => (entries = entries.filter((_, j) => j !== i))}
              >{t('common.remove')}</button
            >
          </li>
        {/each}
      </ul>
    {/if}
    <div class="mb-4">
      <PrincipalPicker
        label={t('principal.searchGroup')}
        exclude={entries.map((entry) => ({ type: entry.principalType, id: entry.principalId }))}
        onselect={add}
      />
    </div>
  {:else if !error}
    <p aria-busy="true" class="mb-4">{t('app.loading')}</p>
  {/if}
</FormDialog>
