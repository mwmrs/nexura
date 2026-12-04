<script lang="ts">
  import type { components } from '../api/schema';
  import { count } from '../format';
  import { t } from '../i18n';
  import { ROLES } from '../roles';
  import { BASE } from '../router.svelte';
  import Tile from './Tile.svelte';

  let { users }: { users: components['schemas']['UserCounts'] } = $props();
</script>

<Tile id="tile-users" title={t('overview.users')}>
  <dl class="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-sm">
    {#each ROLES as role (role)}
      <dt>
        <a class="hover:underline" href="{BASE}/users?role={role}&state=active"
          >{t(`role.${role}`)}</a
        >
      </dt>
      <dd class="text-right tabular-nums">{count(users[role])}</dd>
    {/each}
    <dt><a class="hover:underline" href="{BASE}/users?state=inactive">{t('user.inactive')}</a></dt>
    <dd class="text-right tabular-nums">{count(users.inactive)}</dd>
    <dt class="text-gray-600">{t('user.pending')}</dt>
    <dd class="text-right tabular-nums">{count(users.invited)}</dd>
    <dt class="text-gray-600">{t('user.locked')}</dt>
    <dd class="text-right tabular-nums" class:text-amber-700={users.locked > 0}>
      {count(users.locked)}
    </dd>
    <dt><a class="hover:underline" href="{BASE}/groups">{t('overview.groups')}</a></dt>
    <dd class="text-right tabular-nums">{count(users.groups)}</dd>
  </dl>
</Tile>
