<script lang="ts">
  import { api } from '../lib/api/client';
  import { problemMessage, send } from '../lib/api/problem';
  import type { components } from '../lib/api/schema';
  import { dateTime } from '../lib/format';
  import { t } from '../lib/i18n';
  import type { MessageKey } from '../lib/i18n/de';
  import { Resource } from '../lib/resource.svelte';
  import { BASE } from '../lib/router.svelte';
  import { session } from '../lib/session.svelte';
  import Alert from '../lib/ui/Alert.svelte';
  import ConfirmDialog from '../lib/ui/ConfirmDialog.svelte';

  type State = components['schemas']['AltTextRunState'];
  type Run = components['schemas']['AltTextRun'];

  const STATUS: Record<Run['status'], MessageKey> = {
    running: 'aiRun.statusRunning',
    paused: 'aiRun.statusPaused',
    done: 'aiRun.statusDone',
    limit_reached: 'aiRun.statusLimitReached',
    cancelled: 'aiRun.statusCancelled',
  };
  const REASON: Record<NonNullable<Run['pauseReason']>, MessageKey> = {
    admin: 'aiRun.reasonAdmin',
    key_invalid: 'aiRun.reasonKeyInvalid',
    no_credits: 'aiRun.reasonNoCredits',
    cost_unknown: 'aiRun.reasonCostUnknown',
    errors: 'aiRun.reasonErrors',
    not_configured: 'aiRun.reasonNotConfigured',
  };

  /** Polling while a run is running. */
  const POLL_MS = 5000;

  const admin = $derived(session.me?.role === 'admin');
  const info = new Resource<State>();
  let reloads = $state(0);
  let error = $state('');
  let busy = $state(false);
  let cancelOpen = $state(false);

  const current = $derived(info.value?.run ?? null);
  const open = $derived(current?.status === 'running' || current?.status === 'paused');
  const notConfigured = $derived.by(() => {
    const ai = session.me?.ai;
    if (!ai?.key) {
      return t('media.aiNoKey');
    }
    return ai.model ? '' : t('media.aiNoModel');
  });

  $effect(() => {
    void reloads;
    if (admin) {
      void info.load(() => api.GET('/api/v1/ai/alt-text/run'));
    }
  });

  $effect(() => {
    if (current?.status !== 'running') {
      return;
    }
    const timer = setInterval(() => reloads++, POLL_MS);
    return () => clearInterval(timer);
  });

  const usd = new Intl.NumberFormat('de-DE', {
    style: 'currency',
    currency: 'USD',
    minimumFractionDigits: 2,
    maximumFractionDigits: 4,
  });

  async function act(action: '' | '/pause' | '/resume' | '/cancel') {
    busy = true;
    try {
      const call =
        action === ''
          ? api.POST('/api/v1/ai/alt-text/run')
          : action === '/pause'
            ? api.POST('/api/v1/ai/alt-text/run/pause')
            : action === '/resume'
              ? api.POST('/api/v1/ai/alt-text/run/resume')
              : api.POST('/api/v1/ai/alt-text/run/cancel');
      const outcome = await send(call);
      error = outcome.ok ? '' : problemMessage(outcome.problem);
      if (outcome.ok) {
        info.value = outcome.data;
      } else {
        reloads++;
      }
    } finally {
      busy = false;
    }
  }

  function percent(run: Run): number {
    return run.total === 0 ? 100 : Math.min(100, Math.round((run.processed / run.total) * 100));
  }
</script>

<div class="mb-4 flex flex-wrap items-center justify-between gap-3">
  <h1 class="text-2xl font-semibold">{t('aiRun.title')}</h1>
  <a href="{BASE}/media" class="text-primary underline">{t('aiRun.backToMedia')}</a>
</div>

{#if !admin}
  <Alert message={t('aiRun.adminOnly')} />
{:else if info.failed}
  <Alert message={t('aiRun.loadFailed')} />
{:else if info.value}
  <p class="mb-4 max-w-prose text-sm text-gray-600">{t('aiRun.intro')}</p>

  {#if notConfigured}
    <Alert message={notConfigured} />
  {/if}
  <Alert message={error} />

  <section class="mb-6 rounded border border-gray-200 bg-white p-4">
    <p>
      {t('aiRun.candidates', { count: String(info.value.candidates) })}
      <a
        class="ml-2 text-sm text-primary underline"
        href="{BASE}/media?kind=image&ai=allowed&alt=missing">{t('aiRun.showCandidates')}</a
      >
    </p>
    {#if !open}
      <button
        type="button"
        class="mt-3 rounded bg-primary px-3 py-1.5 text-white disabled:opacity-50"
        disabled={busy || !info.value.configured || info.value.candidates === 0}
        onclick={() => act('')}>{t('aiRun.start')}</button
      >
    {/if}
  </section>

  {#if current}
    <section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="ai-run-heading">
      <h2 id="ai-run-heading" class="mb-3 text-lg font-semibold">
        {open ? t('aiRun.current') : t('aiRun.last')}
      </h2>
      <p class="mb-2 font-medium" data-testid="run-status">
        {t(STATUS[current.status])}{#if current.pauseReason}:
          {t(REASON[current.pauseReason])}{/if}
      </p>
      <progress class="mb-3 h-2 w-full" max="100" value={percent(current)}
        >{percent(current)} %</progress
      >
      <dl class="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-1 text-sm">
        <dt class="text-gray-600">{t('aiRun.progress')}</dt>
        <dd>{t('aiRun.progressValue', {
            processed: String(current.processed),
            total: String(current.total),
          })}</dd>
        <dt class="text-gray-600">{t('aiRun.written')}</dt>
        <dd>{current.written}</dd>
        <dt class="text-gray-600">{t('aiRun.failed')}</dt>
        <dd>{current.failed}</dd>
        <dt class="text-gray-600">{t('aiRun.cost')}</dt>
        <dd>
          {t('aiRun.costValue', {
            spent: usd.format(current.costSpent),
            limit: usd.format(current.costLimit),
          })}
        </dd>
        <dt class="text-gray-600">{t('aiRun.model')}</dt>
        <dd>{current.model}</dd>
        <dt class="text-gray-600">{t('aiRun.startedAt')}</dt>
        <dd>{dateTime(current.startedAt)}</dd>
        {#if current.finishedAt}
          <dt class="text-gray-600">{t('aiRun.finishedAt')}</dt>
          <dd>{dateTime(current.finishedAt)}</dd>
        {/if}
      </dl>
      {#if open}
        <div class="mt-4 flex flex-wrap gap-2">
          {#if current.status === 'running'}
            <button
              type="button"
              class="rounded border border-gray-300 px-3 py-1.5 disabled:opacity-50"
              disabled={busy}
              onclick={() => act('/pause')}>{t('aiRun.pause')}</button
            >
          {:else}
            <button
              type="button"
              class="rounded bg-primary px-3 py-1.5 text-white disabled:opacity-50"
              disabled={busy || !info.value.configured}
              onclick={() => act('/resume')}>{t('aiRun.resume')}</button
            >
          {/if}
          <button
            type="button"
            class="rounded border border-red-300 px-3 py-1.5 text-red-700 disabled:opacity-50"
            disabled={busy}
            onclick={() => (cancelOpen = true)}>{t('aiRun.cancel')}</button
          >
        </div>
      {/if}
    </section>
  {/if}
{/if}

<ConfirmDialog
  bind:open={cancelOpen}
  title={t('aiRun.cancelConfirm')}
  text={t('aiRun.cancelText')}
  confirmLabel={t('aiRun.cancel')}
  onconfirm={() => act('/cancel')}
/>
