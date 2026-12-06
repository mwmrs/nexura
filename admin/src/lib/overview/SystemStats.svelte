<script lang="ts">
  import type { components } from '../api/schema';
  import { shellIsCurrent } from '../build';
  import { dateTime } from '../format';
  import { t } from '../i18n';
  import Tile from './Tile.svelte';

  let { system }: { system: components['schemas']['SystemInfo'] } = $props();

  // The bundle carries no version (its assets are public). The server delivers the admin of its own
  // build, so a tab whose entry script matches the served shell has the server's version and time.
  let current = $state<boolean | null>(null);
  $effect(() => {
    void shellIsCurrent().then((value) => (current = value));
  });
</script>

{#snippet row(label: string, value: string)}
  <dt class="text-gray-600">{label}</dt>
  <dd class="break-all">{value}</dd>
{/snippet}

<Tile id="tile-system" title={t('overview.system')}>
  <dl class="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
    {@render row(t('overview.version'), system.version)}
    {@render row(t('overview.commit'), system.commit)}
    {@render row(t('overview.builtAt'), dateTime(system.builtAt) || t('overview.unknown'))}
    {@render row(t('overview.startedAt'), dateTime(system.startedAt))}
    {@render row(t('overview.java'), system.java)}
    {@render row(
      t('overview.database'),
      `PostgreSQL ${system.postgres}` +
        (system.schemaVersion
          ? ` · ${t('overview.schema', { version: system.schemaVersion })}`
          : ''),
    )}
    <dt class="text-gray-600">{t('overview.objectStorage')}</dt>
    <dd class="break-all">
      {t('overview.storageTarget', {
        endpoint: system.storage.endpoint,
        bucket: system.storage.bucket,
      })} ·
      <span class={system.storage.reachable ? 'text-green-700' : 'font-medium text-red-700'}>
        {system.storage.reachable ? t('overview.reachable') : t('overview.unreachable')}
      </span>
    </dd>
    {@render row(t('overview.theme'), `${system.theme.title} ${system.theme.version}`)}
    {@render row(
      t('overview.plugins'),
      t('overview.pluginCount', {
        enabled: String(system.pluginsEnabled),
        installed: String(system.pluginsInstalled),
      }),
    )}
    {#if current !== null}
      <dt class="text-gray-600">{t('overview.adminUi')}</dt>
      <dd class:text-amber-700={!current}>
        {current ? t('overview.adminCurrent') : t('overview.adminOutdated')}
      </dd>
    {/if}
  </dl>
</Tile>
