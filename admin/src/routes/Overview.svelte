<script lang="ts">
  import { t } from '../lib/i18n';
  import { session } from '../lib/session.svelte';
</script>

<h1 class="mb-4 text-2xl font-semibold">{t('overview.title')}</h1>
<p>{t('overview.welcome', { name: session.me?.displayName ?? '' })}</p>
