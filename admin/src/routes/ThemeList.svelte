<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { t } from '../lib/i18n';
  import PhotoField from '../lib/media/PhotoField.svelte';
  import { Resource } from '../lib/resource.svelte';
  import SchemaForm from '../lib/settings/SchemaForm.svelte';
  import {
    fieldsOf,
    formValues,
    settingsFrom,
    type SettingField,
    type SettingValue,
  } from '../lib/settings/schema';
  import Alert from '../lib/ui/Alert.svelte';

  type ThemeDetail = components['schemas']['ThemeDetail'];
  type SiteIcon = components['schemas']['SiteIcon'];
  type ThemeList = components['schemas']['ThemeList'];

  const list = new Resource<ThemeList>();
  const icon = new Resource<SiteIcon>();
  let iconId = $state<string | null>(null);
  let iconError = $state('');
  let fields = $state<Record<string, SettingField[]>>({});
  let values = $state<Record<string, Record<string, SettingValue | null>>>({});
  let problems = $state<Record<string, Problem | null>>({});
  let message = $state('');
  let error = $state('');
  let busy = $state<string | null>(null);

  $effect(() => {
    void icon
      .load(() => api.GET('/api/v1/site-icon'))
      .then(() => {
        iconId = icon.value?.mediaId ?? null;
      });
  });

  $effect(() => {
    void list
      .load(() => api.GET('/api/v1/themes'))
      .then(() => {
        for (const theme of list.value?.items ?? []) {
          fill(theme);
        }
      });
  });

  function fill(theme: ThemeDetail) {
    fields[theme.name] = fieldsOf(theme.settingsSchema);
    values[theme.name] = formValues(fields[theme.name]!, theme.settings);
    problems[theme.name] = null;
  }

  /** Field errors of one theme, by setting name ("settings.accent" → "accent"). */
  function errorsOf(name: string): Record<string, string> {
    const result: Record<string, string> = {};
    for (const [field, text] of Object.entries(fieldErrors(problems[name] ?? null))) {
      if (field.startsWith('settings.')) {
        result[field.substring('settings.'.length)] = text;
      }
    }
    return result;
  }

  function replace(updated: ThemeDetail) {
    if (list.value) {
      list.value.items = list.value.items.map((theme) =>
        theme.name === updated.name
          ? updated
          : { ...theme, active: updated.active ? false : theme.active },
      );
    }
    fill(updated);
  }

  /** Saved at once; a refused image goes back to the previous one. */
  async function saveIcon(next: string | null) {
    const outcome = await send(
      api.PUT('/api/v1/site-icon', { body: { mediaId: next ?? undefined } }),
    );
    if (!outcome.ok) {
      iconId = icon.value?.mediaId ?? null;
      iconError = fieldErrors(outcome.problem).mediaId ?? '';
      message = '';
      error = problemMessage(outcome.problem);
      return;
    }
    icon.value = outcome.data;
    iconId = outcome.data.mediaId ?? null;
    iconError = '';
    error = '';
    message = t('common.saved');
  }

  async function activate(theme: ThemeDetail) {
    busy = theme.name;
    const outcome = await send(api.PUT('/api/v1/themes/active', { body: { name: theme.name } }));
    busy = null;
    if (!outcome.ok) {
      message = '';
      error = problemMessage(outcome.problem);
      return;
    }
    replace(outcome.data);
    error = '';
    message = t('theme.activated', { name: theme.title });
  }

  async function submit(event: SubmitEvent, theme: ThemeDetail) {
    event.preventDefault();
    busy = theme.name;
    const outcome = await send(
      api.PUT('/api/v1/themes/{name}/settings', {
        params: { path: { name: theme.name }, header: { 'If-Match': ifMatch(theme.version) } },
        body: { settings: settingsFrom(fields[theme.name] ?? [], values[theme.name] ?? {}) },
      }),
    );
    busy = null;
    if (!outcome.ok) {
      problems[theme.name] = outcome.problem;
      message = '';
      error = problemMessage(outcome.problem);
      return;
    }
    replace(outcome.data);
    error = '';
    message = t('common.saved');
  }
</script>

<h1 class="mb-2 text-2xl font-semibold">{t('theme.title')}</h1>
<p class="mb-4 text-gray-700">{t('theme.intro')}</p>

<Alert kind="success" {message} />
<Alert message={error} />

{#if icon.failed}
  <Alert message={t('common.loadFailed')} />
{:else if icon.value}
  <div class="mb-4">
    <PhotoField
      bind:value={iconId}
      texts="siteIcon"
      error={iconError}
      hint={t('siteIcon.hint')}
      onchange={(value) => void saveIcon(value)}
    />
  </div>
{/if}

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  {#each list.value.items as theme (theme.name)}
    <details
      class="group mb-4 rounded border border-gray-200 bg-white"
      aria-labelledby="theme-{theme.name}-title"
    >
      <summary
        class="flex cursor-pointer list-none [&::-webkit-details-marker]:hidden flex-wrap items-center gap-3 p-4"
      >
        <span class="text-gray-500 transition-transform group-open:rotate-90" aria-hidden="true"
          >▶</span
        >
        <h2 id="theme-{theme.name}-title" class="text-lg font-semibold">
          {theme.title}
          {#if theme.themeVersion}
            <span class="text-sm font-normal text-gray-600">{theme.themeVersion}</span>
          {/if}
        </h2>
        <span class="ml-auto flex gap-2 text-sm">
          {#if theme.active}
            <span class="rounded bg-green-100 px-2 py-0.5 text-green-800">{t('theme.active')}</span>
          {/if}
          {#if theme.errors.length > 0}
            <span class="rounded bg-red-100 px-2 py-0.5 text-red-800">{t('theme.faulty')}</span>
          {/if}
        </span>
      </summary>
      <div class="border-t border-gray-200 p-4">
        <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
          <p class="text-sm text-gray-600">
            {theme.name} · {theme.builtIn ? t('theme.builtIn') : t('theme.installed')}
          </p>
          {#if !theme.active && theme.errors.length === 0}
            <button
              type="button"
              class="rounded border border-gray-300 px-3 py-1.5"
              disabled={busy === theme.name}
              aria-label="{t('theme.activate')}: {theme.title}"
              onclick={() => activate(theme)}>{t('theme.activate')}</button
            >
          {/if}
        </div>
        {#if theme.errors.length > 0}
          <div class="rounded border border-red-200 bg-red-50 p-3 text-red-800">
            <p>{t('theme.invalid')}</p>
            <ul class="list-disc pl-5">
              {#each theme.errors as problem, index (index)}
                <li><code>{problem}</code></li>
              {/each}
            </ul>
          </div>
        {:else if (fields[theme.name] ?? []).length > 0 && values[theme.name]}
          <form onsubmit={(event) => submit(event, theme)} novalidate>
            <h3 class="mb-2 font-medium">{t('theme.settings')}</h3>
            {#if !theme.active}
              <p class="mb-2 text-sm text-gray-600">{t('theme.inactiveSettings')}</p>
            {/if}
            <SchemaForm
              fields={fields[theme.name] ?? []}
              bind:values={values[theme.name]!}
              errors={errorsOf(theme.name)}
              idPrefix="theme-{theme.name}"
            />
            <button
              type="submit"
              class="rounded bg-primary px-3 py-1.5 text-white"
              disabled={busy === theme.name}
              aria-label="{t('theme.saveSettings')}: {theme.title}"
              >{t('theme.saveSettings')}</button
            >
          </form>
        {/if}
      </div>
    </details>
  {/each}
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}
