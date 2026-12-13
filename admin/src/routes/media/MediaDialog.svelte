<script lang="ts">
  import { Dialog } from 'bits-ui';
  import { api } from '../../lib/api/client';
  import { fieldErrors, ifMatch, problemMessage, send, type Problem } from '../../lib/api/problem';
  import type { components } from '../../lib/api/schema';
  import { dateTime } from '../../lib/format';
  import { t } from '../../lib/i18n';
  import {
    KIND_BADGES,
    kindOf,
    setAiAllowed,
    type Media,
    type MediaVisibility,
  } from '../../lib/media/media';
  import { Resource } from '../../lib/resource.svelte';
  import { session } from '../../lib/session.svelte';
  import { BASE } from '../../lib/router.svelte';
  import Alert from '../../lib/ui/Alert.svelte';
  import ConfirmDialog from '../../lib/ui/ConfirmDialog.svelte';
  import Field from '../../lib/ui/Field.svelte';

  // A medium of the library: preview, details, alt text, caption, visibility, where it is used
  // and deleting (SPEC §15).

  type MediaUsage = components['schemas']['MediaUsage'];

  let {
    open = $bindable(false),
    media,
    onchanged,
  }: {
    open?: boolean;
    media: Media | null;
    /** After saving or deleting; `message` confirms it on the page. */
    onchanged: (message: string) => void;
  } = $props();

  const usage = new Resource<MediaUsage>();
  let form = $state({ alt: '', caption: '', visibility: 'protected' as MediaVisibility });
  let problem = $state<Problem | null>(null);
  let busy = $state(false);
  // Saved at once and apart from the form: the flag does not change the version (#101).
  let aiAllowed = $state(false);
  let aiBusy = $state(false);
  // The last AI suggestion (#101); saved as AI text only if the field still holds it unchanged.
  let suggested = $state<string | null>(null);
  let suggesting = $state(false);
  let aiProblem = $state<Problem | null>(null);
  const admin = $derived(session.me?.role === 'admin');
  // Why the admin cannot ask for a suggestion now, or '' if they can.
  const aiBlocked = $derived.by(() => {
    if (!media) {
      return '';
    }
    const ai = session.me?.ai;
    if (!ai?.key) {
      return t('media.aiNoKey');
    }
    if (!ai.model) {
      return t('media.aiNoModel');
    }
    if (!aiAllowed) {
      return t('media.aiNotAllowed');
    }
    if (media.alt && !media.altAi) {
      return t('media.aiHasAlt');
    }
    return '';
  });
  let confirmOpen = $state(false);
  const errors = $derived(fieldErrors(problem));
  const general = $derived(
    problem === null || ['alt', 'caption', 'visibility'].some((field) => errors[field])
      ? ''
      : problemMessage(problem),
  );
  const id = $props.id();

  $effect.pre(() => {
    if (open && media) {
      form = { alt: media.alt ?? '', caption: media.caption ?? '', visibility: media.visibility };
      aiAllowed = media.aiAllowed;
      suggested = null;
      aiProblem = null;
      problem = null;
    }
  });

  $effect(() => {
    if (open && media) {
      const current = media.id;
      void usage.load(() =>
        api.GET('/api/v1/media/{id}/usage', { params: { path: { id: current } } }),
      );
    }
  });

  // The references from content the viewer may not see, which also block deleting.
  function hiddenText(value: MediaUsage): string {
    const one = value.hidden === 1;
    if (value.items.length === 0) {
      return t(one ? 'media.usageOnlyHiddenOne' : 'media.usageOnlyHidden', {
        count: String(value.hidden),
      });
    }
    return t(one ? 'media.usageHiddenOne' : 'media.usageHidden', { count: String(value.hidden) });
  }

  function size(bytes: number): string {
    return bytes < 1024 * 1024
      ? `${Math.max(1, Math.round(bytes / 1024))} KB`
      : `${(bytes / (1024 * 1024)).toFixed(1).replace('.', ',')} MB`;
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (!media) {
      return;
    }
    busy = true;
    try {
      const outcome = await send(
        api.PUT('/api/v1/media/{id}', {
          params: { path: { id: media.id }, header: { 'If-Match': ifMatch(media.version) } },
          body: {
            alt: form.alt.trim() || undefined,
            caption: form.caption.trim() || undefined,
            visibility: form.visibility,
            altAi: suggested !== null && form.alt.trim() === suggested ? true : undefined,
          },
        }),
      );
      if (!outcome.ok) {
        problem = outcome.problem;
        return;
      }
      open = false;
      onchanged(t('common.saved'));
    } finally {
      busy = false;
    }
  }

  async function suggest() {
    if (!media) {
      return;
    }
    suggesting = true;
    aiProblem = null;
    try {
      const outcome = await send(
        api.POST('/api/v1/media/{id}/alt-suggestion', { params: { path: { id: media.id } } }),
      );
      if (!outcome.ok) {
        aiProblem = outcome.problem;
        return;
      }
      suggested = outcome.data.alt;
      form.alt = outcome.data.alt;
    } finally {
      suggesting = false;
    }
  }

  function resetAi() {
    suggested = null;
    form.alt = '';
  }

  async function toggleAi(event: Event) {
    if (!media) {
      return;
    }
    const input = event.currentTarget as HTMLInputElement;
    const wanted = input.checked;
    aiBusy = true;
    try {
      const outcome = await setAiAllowed(wanted, [media.id]);
      if (!outcome.ok) {
        problem = outcome.problem;
        input.checked = aiAllowed;
        return;
      }
      aiAllowed = wanted;
      onchanged(t('common.saved'));
    } finally {
      aiBusy = false;
    }
  }

  async function remove() {
    if (!media) {
      return;
    }
    const outcome = await send(
      api.DELETE('/api/v1/media/{id}', {
        params: { path: { id: media.id }, header: { 'If-Match': ifMatch(media.version) } },
      }),
    );
    if (!outcome.ok) {
      problem = outcome.problem;
      return;
    }
    open = false;
    onchanged(t('media.deleted'));
  }
</script>

<Dialog.Root bind:open>
  <Dialog.Portal>
    <Dialog.Overlay class="fixed inset-0 z-40 bg-black/40" />
    <Dialog.Content
      class="fixed top-1/2 left-1/2 z-50 max-h-[calc(100%-2rem)] w-[calc(100%-2rem)] max-w-3xl -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded bg-white p-6 shadow-lg"
    >
      {#if media}
        <Dialog.Title class="mb-4 text-lg font-semibold break-all"
          >{t('media.details', { name: media.filename })}</Dialog.Title
        >
        <Alert message={general} />
        <div class="grid gap-6 md:grid-cols-2">
          <div>
            <div class="flex items-center justify-center rounded bg-gray-100">
              {#if media.thumbnailUrl}
                <img
                  src={media.thumbnailUrl}
                  alt=""
                  width={media.width}
                  height={media.height}
                  class="max-h-80 w-auto object-contain"
                />
              {:else if kindOf(media) === 'audio'}
                <audio class="m-4 w-full" src={media.url} controls preload="none"></audio>
              {:else if kindOf(media) === 'video'}
                <!-- svelte-ignore a11y_media_has_caption (a preview of the stored file) -->
                <video class="max-h-80 w-full" src={media.url} controls preload="metadata"></video>
              {:else}
                <span class="py-16 text-2xl font-semibold text-gray-600" aria-hidden="true"
                  >{KIND_BADGES[kindOf(media)]}</span
                >
              {/if}
            </div>
            <dl class="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
              <dt class="text-gray-600">{t('media.type')}</dt>
              <dd>{media.mimeType}</dd>
              <dt class="text-gray-600">{t('media.size')}</dt>
              <dd>{size(media.sizeBytes)}</dd>
              {#if media.width && media.height}
                <dt class="text-gray-600">{t('media.dimensions')}</dt>
                <dd>{media.width} × {media.height} px</dd>
              {/if}
              <dt class="text-gray-600">{t('media.uploadedBy')}</dt>
              <dd>{media.uploaderName ?? '–'}</dd>
              <dt class="text-gray-600">{t('media.uploadedAt')}</dt>
              <dd>{dateTime(media.createdAt)}</dd>
            </dl>
            <a
              class="mt-2 inline-block text-primary hover:underline"
              href={media.url}
              target="_blank"
              rel="noopener">{t('media.open')}</a
            >
          </div>

          <div>
            <form onsubmit={save} novalidate>
              <fieldset disabled={!media.permissions.write || busy}>
                {#if media.thumbnailUrl}
                  <Field
                    id="{id}-alt"
                    label={t('media.alt')}
                    error={errors.alt}
                    hint={t('media.altHint')}
                  >
                    <input
                      id="{id}-alt"
                      class="w-full rounded border border-gray-300 px-3 py-1.5"
                      aria-describedby="{id}-alt-hint"
                      aria-invalid={errors.alt ? true : undefined}
                      bind:value={form.alt}
                    />
                  </Field>
                  {#if suggested !== null}
                    <p class="-mt-2 mb-3 text-sm text-gray-600">
                      <span class="rounded bg-gray-200 px-1.5 py-0.5 text-xs font-medium"
                        >{form.alt.trim() === suggested
                          ? t('media.aiSuggested')
                          : t('media.aiSuggestedEdited')}</span
                      >
                      {t('media.aiSuggestedHint')}
                    </p>
                  {:else if media.altAi && form.alt.trim() === (media.alt ?? '')}
                    <p class="-mt-2 mb-3 text-sm text-gray-600">
                      <span class="rounded bg-gray-200 px-1.5 py-0.5 text-xs font-medium"
                        >{t('media.altAi')}</span
                      >
                      {t('media.altAiHint')}
                    </p>
                  {/if}
                  {#if admin}
                    <div class="-mt-1 mb-3 flex flex-wrap items-center gap-2 text-sm">
                      <button
                        type="button"
                        class="rounded border border-gray-300 px-3 py-1 hover:bg-gray-100 disabled:opacity-50"
                        disabled={aiBlocked !== '' || suggesting}
                        aria-describedby={aiBlocked ? `${id}-ai-blocked` : undefined}
                        onclick={suggest}
                        >{media.altAi ? t('media.aiRegenerate') : t('media.aiSuggest')}</button
                      >
                      {#if media.altAi}
                        <button
                          type="button"
                          class="rounded px-3 py-1 hover:bg-gray-100"
                          title={t('media.aiResetHint')}
                          onclick={resetAi}>{t('media.aiReset')}</button
                        >
                      {/if}
                      {#if suggesting}
                        <span aria-live="polite" aria-busy="true">{t('media.aiSuggesting')}</span>
                      {:else if aiBlocked}
                        <span id="{id}-ai-blocked" class="text-gray-600">{aiBlocked}</span>
                      {/if}
                    </div>
                    {#if aiProblem}
                      <Alert message={problemMessage(aiProblem)} />
                    {/if}
                  {/if}
                {/if}
                <Field id="{id}-caption" label={t('media.caption')} error={errors.caption}>
                  <textarea
                    id="{id}-caption"
                    rows="2"
                    class="w-full rounded border border-gray-300 px-3 py-1.5"
                    aria-invalid={errors.caption ? true : undefined}
                    bind:value={form.caption}></textarea>
                </Field>
                <Field
                  id="{id}-visibility"
                  label={t('media.visibility')}
                  error={errors.visibility}
                  hint={t('media.visibilityHint')}
                >
                  <select
                    id="{id}-visibility"
                    class="w-full rounded border border-gray-300 px-2 py-1.5"
                    aria-describedby="{id}-visibility-hint"
                    bind:value={form.visibility}
                  >
                    <option value="public">{t('media.public')}</option>
                    <option value="protected">{t('media.protected')}</option>
                  </select>
                </Field>
              </fieldset>
              <div class="flex flex-wrap justify-end gap-2">
                {#if media.permissions.delete}
                  <button
                    type="button"
                    class="mr-auto rounded px-3 py-1.5 text-red-700 hover:bg-red-50"
                    onclick={() => (confirmOpen = true)}>{t('common.delete')}</button
                  >
                {/if}
                <Dialog.Close type="button" class="rounded px-3 py-1.5 hover:bg-gray-100"
                  >{t('common.close')}</Dialog.Close
                >
                {#if media.permissions.write}
                  <button
                    type="submit"
                    class="rounded bg-primary px-3 py-1.5 text-white disabled:opacity-50"
                    disabled={busy}>{t('common.save')}</button
                  >
                {/if}
              </div>
            </form>

            {#if media.thumbnailUrl}
              <div class="mt-4 text-sm">
                <label class="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={aiAllowed}
                    disabled={!media.permissions.aiAllowed || aiBusy}
                    aria-describedby="{id}-ai-hint"
                    onchange={toggleAi}
                  />
                  {t('media.aiAllowed')}
                </label>
                <p id="{id}-ai-hint" class="mt-1 text-gray-600">{t('media.aiAllowedHint')}</p>
              </div>
            {/if}

            <section class="mt-6" aria-labelledby="{id}-usage">
              <h3 id="{id}-usage" class="mb-2 font-semibold">{t('media.usage')}</h3>
              {#if usage.failed}
                <Alert message={t('common.loadFailed')} />
              {:else if usage.value}
                {#if usage.value.photoUsers > 0}
                  <p class="mb-1 text-sm">
                    {usage.value.photoUsers === 1
                      ? t('media.usagePhotoOne')
                      : t('media.usagePhoto', { count: String(usage.value.photoUsers) })}
                  </p>
                {/if}
                {#if usage.value.siteIcon}
                  <p class="mb-1 text-sm">{t('media.usageSiteIcon')}</p>
                {/if}
                {#if usage.value.items.length === 0 && usage.value.hidden === 0}
                  {#if usage.value.photoUsers === 0 && !usage.value.siteIcon}
                    <p class="text-sm text-gray-600">{t('media.unused')}</p>
                  {/if}
                {:else}
                  <ul class="space-y-1">
                    {#each usage.value.items as item (item.id)}
                      <li>
                        <a
                          class="text-primary hover:underline"
                          href="{BASE}/{item.type === 'post' ? 'posts' : 'pages'}/{item.id}"
                          >{item.title || t('content.untitled')}</a
                        >
                        <span class="text-sm text-gray-600">
                          ({t(`status.${item.status}`)}{item.featured
                            ? ', ' + t('media.usageFeatured')
                            : ''})</span
                        >
                      </li>
                    {/each}
                  </ul>
                  {#if usage.value.total > usage.value.items.length}
                    <p class="mt-1 text-sm text-gray-600">
                      {t('media.usageMore', { count: String(usage.value.items.length) })}
                    </p>
                  {/if}
                  {#if usage.value.hidden > 0}
                    <p class="mt-1 text-sm text-gray-600">{hiddenText(usage.value)}</p>
                  {/if}
                {/if}
              {:else}
                <p aria-busy="true">{t('app.loading')}</p>
              {/if}
            </section>
          </div>
        </div>
      {/if}
    </Dialog.Content>
  </Dialog.Portal>
</Dialog.Root>

<ConfirmDialog
  bind:open={confirmOpen}
  title={media ? t('media.deleteConfirm', { name: media.filename }) : ''}
  confirmLabel={t('common.delete')}
  onconfirm={remove}
/>
