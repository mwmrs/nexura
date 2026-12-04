<script lang="ts">
  import type { components } from '../api/schema';
  import { BUILD } from '../build';
  import { dateTime } from '../format';
  import { t } from '../i18n';
  import Tile from './Tile.svelte';

  let { system }: { system: components['schemas']['SystemInfo'] } = $props();

  // Both come from one Maven build; a difference means this tab still runs an older admin.
  const mismatch = $derived(system.version !== BUILD.version || system.commit !== BUILD.commit);
</script>

{#snippet row(label: string, value: string)}
  <dt class="text-gray-600">{label}</dt>
  <dd class="break-all">{value}</dd>
{/snippet}

<Tile id="tile-system" title={t('overview.system')}>
  <dl class="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
    <dt class="col-span-2 mt-1 font-medium">{t('overview.server')}</dt>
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
    {@render row(t('overview.theme'), `${system.theme.title} ${system.theme.version}`)}
    {@render row(
      t('overview.plugins'),
      t('overview.pluginCount', {
        enabled: String(system.pluginsEnabled),
        installed: String(system.pluginsInstalled),
      }),
    )}
    <dt class="col-span-2 mt-2 font-medium">{t('overview.adminUi')}</dt>
    {@render row(t('overview.version'), BUILD.version)}
    {@render row(t('overview.commit'), BUILD.commit)}
    {@render row(t('overview.builtAt'), dateTime(BUILD.time))}
  </dl>
  {#if mismatch}
    <p role="status" class="mt-2 text-sm text-amber-700">{t('overview.mismatch')}</p>
  {/if}
</Tile>
