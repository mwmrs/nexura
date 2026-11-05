<script lang="ts">
  import { api } from '../lib/api/client';
  import {
    fieldErrors,
    ifMatch,
    problemMessage,
    ruleMessage,
    send,
    type Problem,
  } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { idParam } from '../lib/format';
  import { t } from '../lib/i18n';
  import type { MessageKey } from '../lib/i18n/de';
  import TargetPicker from '../lib/menus/TargetPicker.svelte';
  import {
    canIndent,
    canMoveDown,
    canMoveUp,
    canOutdent,
    fieldPath,
    fromDetail,
    indent,
    itemAt,
    kindKey,
    moveDown,
    moveUp,
    newKey,
    outdent,
    remove,
    replace,
    toInput,
    type EditItem,
    type Path,
  } from '../lib/menus/tree';
  import { Resource } from '../lib/resource.svelte';
  import { BASE, type Router } from '../lib/router.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';
  import Field from '../lib/ui/Field.svelte';
  import FormDialog from '../lib/ui/FormDialog.svelte';
  import NotFound from './NotFound.svelte';

  type MenuDetail = components['schemas']['MenuDetail'];
  type TargetType = components['schemas']['TargetType'];
  type ItemForm = {
    label: string;
    targetType: TargetType;
    targetId?: number;
    target: components['schemas']['MenuTarget'] | null;
    url: string;
    openInNewTab: boolean;
  };

  const TARGET_TYPES: TargetType[] = ['content', 'term', 'url'];
  /** Field names of an item in the server's errors and the labels they are shown with. */
  const ITEM_FIELDS: Record<string, MessageKey> = {
    label: 'menu.label',
    targetType: 'menu.targetType',
    targetId: 'menu.targetType',
    url: 'menu.url',
    children: 'menu.items',
  };

  let { router, params }: { router: Router; params: { id: string } } = $props();

  const id = $derived(idParam(params.id));
  const detail = new Resource<MenuDetail>();
  const theme = new Resource<components['schemas']['ActiveTheme']>();
  let name = $state('');
  let location = $state('');
  let items = $state<EditItem[]>([]);
  let saved = $state('');
  let problem = $state<Problem | null>(null);
  let message = $state('');
  let error = $state('');
  let confirmOpen = $state(false);

  let itemOpen = $state(false);
  /** The item being edited; null for a new one. */
  let itemPath = $state<Path | null>(null);
  let itemForm = $state<ItemForm>(emptyItem());
  let itemError = $state('');

  const menu = $derived(detail.value);
  // Read only while the dialog is open: the path may be gone after the tree changed.
  const itemTitle = $derived(
    !itemOpen || itemPath === null
      ? t('menu.addItemTitle')
      : t('menu.editItemTitle', { label: itemAt(items, itemPath).label }),
  );
  const errors = $derived(fieldErrors(problem));
  const dirty = $derived(snapshot() !== saved);
  const locations = $derived.by(() => {
    const offered = theme.value?.menuLocations ?? [];
    // A location the active theme no longer offers stays selectable while the menu has it.
    const current = menu?.location;
    return current && !offered.some((l) => l.name === current)
      ? [...offered, { name: current, label: current }]
      : offered;
  });

  $effect(() => {
    const current = id;
    if (current !== undefined) {
      void detail
        .load(() => api.GET('/api/v1/menus/{id}', { params: { path: { id: current } } }))
        .then(() => detail.value && fill(detail.value));
    }
  });

  $effect(() => {
    void theme.load(() => api.GET('/api/v1/themes/active'));
  });

  function snapshot(): string {
    return JSON.stringify({ name: name.trim(), location, items: toInput(items) });
  }

  function fill(value: MenuDetail) {
    name = value.name;
    location = value.location ?? '';
    items = fromDetail(value.items);
    saved = snapshot();
  }

  function emptyItem(): ItemForm {
    return { label: '', targetType: 'content', target: null, url: '', openInNewTab: false };
  }

  /** The server's errors for one item, without those of its children. */
  function itemErrors(path: Path): string[] {
    const prefix = fieldPath(path);
    return (problem?.errors ?? []).flatMap((e) => {
      if (e.field === prefix) {
        return [ruleMessage(e.message)];
      }
      const field = e.field.startsWith(prefix + '.') ? e.field.slice(prefix.length + 1) : '';
      const key = ITEM_FIELDS[field];
      return key ? [`${t(key)} ${ruleMessage(e.message)}`] : [];
    });
  }

  function describe(item: EditItem): string {
    if (item.targetType === 'url') {
      return item.url ?? '';
    }
    if (item.target === null || item.target.missing) {
      return t('menu.missing');
    }
    const kind = kindKey(item.target.kind);
    const text = kind ? `${t(kind)}: ${item.target.title ?? ''}` : (item.target.title ?? '');
    return item.target.status && item.target.status !== 'published'
      ? `${text} (${t('menu.notLive')})`
      : text;
  }

  function change(next: EditItem[]) {
    items = next;
    message = '';
    // Server errors refer to positions, which no longer match.
    problem = null;
    error = '';
  }

  function openItem(path: Path | null) {
    itemPath = path;
    if (path === null) {
      itemForm = emptyItem();
    } else {
      const item = itemAt(items, path);
      itemForm = {
        label: item.label,
        targetType: item.targetType,
        targetId: item.targetId,
        target: item.target,
        url: item.url ?? '',
        openInNewTab: item.openInNewTab,
      };
    }
    itemError = '';
    itemOpen = true;
  }

  async function saveItem(): Promise<boolean> {
    const label = itemForm.label.trim();
    if (label === '') {
      itemError = `${t('menu.label')} ${ruleMessage('must not be empty')}`;
      return false;
    }
    if (
      itemForm.targetType === 'url' ? itemForm.url.trim() === '' : itemForm.targetId === undefined
    ) {
      itemError = t('menu.chooseTarget');
      return false;
    }
    const isUrl = itemForm.targetType === 'url';
    const fields = {
      label,
      targetType: itemForm.targetType,
      targetId: isUrl ? undefined : itemForm.targetId,
      url: isUrl ? itemForm.url.trim() : undefined,
      openInNewTab: itemForm.openInNewTab,
      target: isUrl ? null : itemForm.target,
    };
    if (itemPath === null) {
      change([...items, { key: newKey(), ...fields, children: [] }]);
    } else {
      const old = itemAt(items, itemPath);
      change(replace(items, itemPath, { ...old, ...fields }));
    }
    return true;
  }

  function chooseType(type: TargetType) {
    if (type !== itemForm.targetType) {
      itemForm = { ...itemForm, targetType: type, targetId: undefined, target: null };
    }
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (menu === null) {
      return;
    }
    const outcome = await send(
      api.PUT('/api/v1/menus/{id}', {
        params: { path: { id: menu.id }, header: { 'If-Match': ifMatch(menu.version) } },
        body: { name: name.trim(), location: location || undefined, items: toInput(items) },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      message = '';
      error = errors.items ? `${t('menu.items')} ${errors.items}` : problemMessage(outcome.problem);
      return;
    }
    problem = null;
    error = '';
    message = t('common.saved');
    detail.value = outcome.data;
    fill(outcome.data);
  }

  async function removeMenu() {
    if (menu === null) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/menus/{id}', {
        params: { path: { id: menu.id }, header: { 'If-Match': ifMatch(menu.version) } },
      }),
    );
    if (outcome.ok) {
      router.navigate(BASE + '/menus');
    } else {
      message = '';
      error = problemMessage(outcome.problem);
    }
  }
</script>

{#snippet branch(list: EditItem[], parent: Path)}
  <ul class={parent.length === 0 ? 'divide-y divide-gray-100' : 'ml-6 border-l border-gray-200'}>
    {#each list as item, index (item.key)}
      {@const path = [...parent, index]}
      {@const problems = itemErrors(path)}
      <li class="py-1">
        <div class="flex flex-wrap items-center justify-between gap-2 px-3 py-1">
          <div class="min-w-0">
            <span class="font-medium">{item.label}</span>
            <span
              class="block text-sm break-all {item.targetType !== 'url' &&
              (item.target === null || item.target.missing)
                ? 'text-red-700'
                : 'text-gray-600'}">{describe(item)}</span
            >
            {#each problems as text, n (n)}
              <span class="block text-sm text-red-700">{text}</span>
            {/each}
          </div>
          <div class="flex flex-wrap gap-1 text-sm">
            <button
              type="button"
              class="rounded border border-gray-300 px-2 py-0.5 disabled:opacity-40"
              aria-label={t('menu.moveUp', { label: item.label })}
              disabled={!canMoveUp(path)}
              onclick={() => change(moveUp(items, path))}>↑</button
            >
            <button
              type="button"
              class="rounded border border-gray-300 px-2 py-0.5 disabled:opacity-40"
              aria-label={t('menu.moveDown', { label: item.label })}
              disabled={!canMoveDown(items, path)}
              onclick={() => change(moveDown(items, path))}>↓</button
            >
            <button
              type="button"
              class="rounded border border-gray-300 px-2 py-0.5 disabled:opacity-40"
              aria-label={t('menu.outdent', { label: item.label })}
              disabled={!canOutdent(path)}
              onclick={() => change(outdent(items, path))}>←</button
            >
            <button
              type="button"
              class="rounded border border-gray-300 px-2 py-0.5 disabled:opacity-40"
              aria-label={t('menu.indent', { label: item.label })}
              disabled={!canIndent(items, path)}
              onclick={() => change(indent(items, path))}>→</button
            >
            <button
              type="button"
              class="px-2 py-0.5 text-primary hover:underline"
              aria-label={t('menu.editItem', { label: item.label })}
              onclick={() => openItem(path)}>{t('common.edit')}</button
            >
            <button
              type="button"
              class="px-2 py-0.5 text-red-700 hover:underline"
              aria-label={t('menu.removeItem', { label: item.label })}
              onclick={() => change(remove(items, path))}>{t('common.remove')}</button
            >
          </div>
        </div>
        {#if item.children.length > 0}
          {@render branch(item.children, path)}
        {/if}
      </li>
    {/each}
  </ul>
{/snippet}

<p class="mb-2">
  <a href="{BASE}/menus" class="text-primary underline">{t('common.backToList')}</a>
</p>

{#if id === undefined}
  <NotFound />
{:else if detail.failed}
  <Alert message={t('error.notFound')} />
{:else if menu}
  <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
    <h1 class="text-2xl font-semibold">{menu.name}</h1>
    <button type="button" class="text-red-700 hover:underline" onclick={() => (confirmOpen = true)}
      >{t('common.delete')}</button
    >
  </div>

  <Alert kind="success" {message} />
  <Alert message={error} />

  <form class="max-w-3xl rounded border border-gray-200 bg-white p-4" onsubmit={save} novalidate>
    <Field id="menu-name" label={t('menu.name')} error={errors.name}>
      <input
        id="menu-name"
        class="w-full rounded border border-gray-300 px-3 py-1.5"
        bind:value={name}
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
        bind:value={location}
      >
        <option value="">{t('menu.noLocation')}</option>
        {#each locations as option (option.name)}
          <option value={option.name}>{option.label}</option>
        {/each}
      </select>
    </Field>

    <fieldset class="mb-4">
      <legend class="mb-1 font-medium">{t('menu.items')}</legend>
      {#if items.length === 0}
        <p class="mb-2 text-sm text-gray-600">{t('menu.noItems')}</p>
      {:else}
        <div class="mb-2 rounded border border-gray-200">
          {@render branch(items, [])}
        </div>
      {/if}
      <button
        type="button"
        class="rounded border border-gray-300 px-3 py-1.5"
        onclick={() => openItem(null)}>{t('menu.addItem')}</button
      >
    </fieldset>

    <div class="flex flex-wrap items-center gap-3">
      <button type="submit" class="rounded bg-primary px-3 py-1.5 text-white"
        >{t('common.save')}</button
      >
      {#if dirty}
        <span class="text-sm text-gray-600">{t('menu.unsaved')}</span>
      {/if}
    </div>
  </form>
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}

<FormDialog
  bind:open={itemOpen}
  title={itemTitle}
  submitLabel={itemPath === null ? t('common.create') : t('common.save')}
  error={itemError}
  onsubmit={saveItem}
>
  <Field id="menu-item-label" label={t('menu.label')}>
    <input
      id="menu-item-label"
      class="w-full rounded border border-gray-300 px-3 py-1.5"
      bind:value={itemForm.label}
    />
  </Field>
  <Field id="menu-item-type" label={t('menu.targetType')}>
    <select
      id="menu-item-type"
      class="w-full rounded border border-gray-300 px-2 py-1.5"
      value={itemForm.targetType}
      onchange={(event) => chooseType(event.currentTarget.value as TargetType)}
    >
      {#each TARGET_TYPES as type (type)}
        <option value={type}>{t(`menu.targetType.${type}`)}</option>
      {/each}
    </select>
  </Field>
  {#if itemForm.targetType === 'url'}
    <Field id="menu-item-url" label={t('menu.url')} hint={t('menu.urlHint')}>
      <input
        id="menu-item-url"
        class="w-full rounded border border-gray-300 px-3 py-1.5"
        aria-describedby="menu-item-url-hint"
        bind:value={itemForm.url}
      />
    </Field>
  {:else}
    {@const searchLabel =
      itemForm.targetType === 'content' ? t('menu.searchContent') : t('menu.searchTerm')}
    <Field id="menu-item-target" label={searchLabel}>
      {#key itemForm.targetType}
        <TargetPicker
          id="menu-item-target"
          label={searchLabel}
          type={itemForm.targetType}
          onselect={(target) =>
            (itemForm = {
              ...itemForm,
              targetId: target.id,
              target,
              label: itemForm.label.trim() === '' ? (target.title ?? '') : itemForm.label,
            })}
        />
      {/key}
    </Field>
    {#if itemForm.targetId !== undefined}
      <p class="-mt-2 mb-4 text-sm text-gray-600">
        {itemForm.target === null || itemForm.target.missing
          ? t('menu.missing')
          : t('menu.chosen', { title: itemForm.target.title ?? '' })}
      </p>
    {/if}
  {/if}
  <label class="mb-2 flex items-center gap-2">
    <input type="checkbox" bind:checked={itemForm.openInNewTab} />
    {t('menu.newTab')}
  </label>
</FormDialog>

<ConfirmDialog
  bind:open={confirmOpen}
  title={t('menu.deleteConfirm', { name: menu?.name ?? '' })}
  confirmLabel={t('common.delete')}
  onconfirm={removeMenu}
/>
