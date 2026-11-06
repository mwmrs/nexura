<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { t } from '../lib/i18n';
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

  type PluginDetail = components['schemas']['PluginDetail'];
  type PluginList = components['schemas']['PluginList'];

  const list = new Resource<PluginList>();
  let fields = $state<Record<string, SettingField[]>>({});
  let values = $state<Record<string, Record<string, SettingValue | null>>>({});
  let problems = $state<Record<string, Problem | null>>({});
  let message = $state('');
  let error = $state('');
  let busy = $state<string | null>(null);

  $effect(() => {
    void list
      .load(() => api.GET('/api/v1/plugins'))
      .then(() => {
        for (const plugin of list.value?.items ?? []) {
          fill(plugin);
        }
      });
  });

  function fill(plugin: PluginDetail) {
    fields[plugin.id] = fieldsOf(plugin.settingsSchema);
    values[plugin.id] = formValues(fields[plugin.id]!, plugin.settings);
    problems[plugin.id] = null;
  }

  /** Field errors of one plugin, by setting name ("settings.count" → "count"). */
  function errorsOf(id: string): Record<string, string> {
    const result: Record<string, string> = {};
    for (const [field, text] of Object.entries(fieldErrors(problems[id] ?? null))) {
      if (field.startsWith('settings.')) {
        result[field.substring('settings.'.length)] = text;
      }
    }
    return result;
  }

  async function save(plugin: PluginDetail, enabled: boolean, settings: Record<string, unknown>) {
    busy = plugin.id;
    const outcome = await send(
      api.PUT('/api/v1/plugins/{id}', {
        params: { path: { id: plugin.id }, header: { 'If-Match': ifMatch(plugin.version) } },
        body: { enabled, settings },
      }),
    );
    busy = null;
    if (!outcome.ok) {
      problems[plugin.id] = outcome.problem;
      message = '';
      error = problemMessage(outcome.problem);
      return;
    }
    if (list.value) {
      list.value.items = list.value.items.map((p) => (p.id === plugin.id ? outcome.data : p));
    }
    fill(outcome.data);
    error = '';
    message =
      enabled === plugin.enabled
        ? t('common.saved')
        : t(enabled ? 'plugin.enabledDone' : 'plugin.disabledDone', { name: plugin.name });
  }

  function toggle(plugin: PluginDetail) {
    void save(plugin, !plugin.enabled, plugin.settings);
  }

  function submit(event: SubmitEvent, plugin: PluginDetail) {
    event.preventDefault();
    void save(
      plugin,
      plugin.enabled,
      settingsFrom(fields[plugin.id] ?? [], values[plugin.id] ?? {}),
    );
  }
</script>

<h1 class="mb-2 text-2xl font-semibold">{t('plugin.title')}</h1>
<p class="mb-4 text-gray-700">{t('plugin.intro')}</p>

<Alert kind="success" {message} />
<Alert message={error} />

{#if list.failed}
  <Alert message={t('common.loadFailed')} />
{:else if list.value}
  {#each list.value.items as plugin (plugin.id)}
    <details
      class="group mb-4 rounded border border-gray-200 bg-white"
      aria-labelledby="plugin-{plugin.id}-title"
    >
      <summary
        class="flex cursor-pointer list-none [&::-webkit-details-marker]:hidden items-center gap-3 p-4"
      >
        <span class="text-gray-500 transition-transform group-open:rotate-90" aria-hidden="true"
          >▶</span
        >
        <h2 id="plugin-{plugin.id}-title" class="text-lg font-semibold">
          {plugin.name}
          <span class="text-sm font-normal text-gray-600">{plugin.pluginVersion}</span>
        </h2>
        <span
          class="ml-auto rounded px-2 py-0.5 text-sm"
          class:bg-green-100={plugin.enabled}
          class:text-green-800={plugin.enabled}
          class:bg-gray-100={!plugin.enabled}
          class:text-gray-700={!plugin.enabled}
          >{plugin.enabled ? t('plugin.active') : t('plugin.inactive')}</span
        >
      </summary>
      <div class="border-t border-gray-200 p-4">
        <div class="mb-3 flex justify-end">
          <button
            type="button"
            class="rounded border border-gray-300 px-3 py-1.5"
            disabled={busy === plugin.id}
            aria-label="{plugin.enabled ? t('plugin.disable') : t('plugin.enable')}: {plugin.name}"
            onclick={() => toggle(plugin)}
            >{plugin.enabled ? t('plugin.disable') : t('plugin.enable')}</button
          >
        </div>
        {#if plugin.description}
          <p class="mb-3 text-gray-700">{plugin.description}</p>
        {/if}
        {#if (fields[plugin.id] ?? []).length > 0 && values[plugin.id]}
          <form onsubmit={(event) => submit(event, plugin)} novalidate>
            <h3 class="mb-2 font-medium">{t('plugin.settings')}</h3>
            <SchemaForm
              fields={fields[plugin.id] ?? []}
              bind:values={values[plugin.id]!}
              errors={errorsOf(plugin.id)}
              idPrefix="plugin-{plugin.id}"
            />
            <button
              type="submit"
              class="rounded bg-primary px-3 py-1.5 text-white"
              disabled={busy === plugin.id}
              aria-label="{t('plugin.saveSettings')}: {plugin.name}"
              >{t('plugin.saveSettings')}</button
            >
          </form>
        {/if}
      </div>
    </details>
  {:else}
    <p class="text-gray-600">{t('plugin.none')}</p>
  {/each}
{:else}
  <p aria-busy="true">{t('app.loading')}</p>
{/if}
