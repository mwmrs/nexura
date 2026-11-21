<script lang="ts">
  import { api } from '../lib/api/client';
  import { fieldErrors, problemMessage, send, type Problem } from '../lib/api/problem';
  import { t } from '../lib/i18n';
  import type { MessageKey } from '../lib/i18n/de';
  import PhotoField from '../lib/media/PhotoField.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';

  // The own profile (SPEC §15): the author photo is saved at once, without re-authentication.

  let problem = $state<Problem | null>(null);
  let message = $state('');
  let photo = $state<string | null>(session.me?.photoMediaId ?? null);

  const errors = $derived(fieldErrors(problem));
  const error = $derived(problem && !errors.photoMediaId ? problemMessage(problem) : '');

  async function save(mediaId: string | null) {
    const outcome = await send(
      api.PUT('/api/v1/profile/photo', { body: { mediaId: mediaId ?? undefined } }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      message = '';
      photo = session.me?.photoMediaId ?? null;
      return;
    }
    problem = null;
    message = t('common.saved');
    photo = outcome.data.mediaId ?? null;
    if (session.me) {
      session.me.photoMediaId = outcome.data.mediaId;
    }
  }
</script>

<h1 class="mb-4 text-2xl font-semibold">{t('profile.title')}</h1>
<Alert kind="success" {message} />
<Alert message={error} />
{#if session.me}
  <div class="grid gap-6 lg:grid-cols-[1fr_20rem]">
    <section class="rounded border border-gray-200 bg-white p-4">
      <dl class="space-y-2">
        <div>
          <dt class="text-sm font-medium text-gray-600">{t('user.displayName')}</dt>
          <dd>{session.me.displayName}</dd>
        </div>
        <div>
          <dt class="text-sm font-medium text-gray-600">{t('user.username')}</dt>
          <dd>{session.me.username}</dd>
        </div>
        <div>
          <dt class="text-sm font-medium text-gray-600">{t('user.role')}</dt>
          <dd>{t(`role.${session.me.role}` as MessageKey)}</dd>
        </div>
      </dl>
      <p class="mt-4 text-sm text-gray-600">{t('profile.accountHint')}</p>
    </section>
    <PhotoField
      bind:value={photo}
      error={errors.photoMediaId}
      hint={t('photo.hint')}
      onchange={(value) => void save(value)}
    />
  </div>
{/if}
