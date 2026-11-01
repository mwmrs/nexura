<script lang="ts">
  import { Dialog } from 'bits-ui';
  import type { Snippet } from 'svelte';
  import { t } from '../i18n';
  import Alert from './Alert.svelte';

  let {
    open = $bindable(false),
    title,
    submitLabel = t('common.save'),
    error = '',
    onsubmit,
    children,
  }: {
    open?: boolean;
    title: string;
    submitLabel?: string;
    /** General error of the last attempt; field errors are shown by the fields. */
    error?: string;
    /** Saves; returns true when the dialog may close. */
    onsubmit: () => Promise<boolean>;
    children: Snippet;
  } = $props();

  let busy = $state(false);

  async function submit(event: SubmitEvent) {
    event.preventDefault();
    busy = true;
    try {
      if (await onsubmit()) {
        open = false;
      }
    } finally {
      busy = false;
    }
  }
</script>

<Dialog.Root bind:open>
  <Dialog.Portal>
    <Dialog.Overlay class="fixed inset-0 z-40 bg-black/40" />
    <Dialog.Content
      class="fixed top-1/2 left-1/2 z-50 max-h-[calc(100%-2rem)] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded bg-white p-6 shadow-lg"
    >
      <Dialog.Title class="mb-4 text-lg font-semibold">{title}</Dialog.Title>
      <form onsubmit={submit} novalidate>
        <Alert message={error} />
        {@render children()}
        <div class="flex justify-end gap-2">
          <Dialog.Close type="button" class="rounded px-3 py-1.5 hover:bg-gray-100"
            >{t('common.cancel')}</Dialog.Close
          >
          <button
            type="submit"
            class="rounded bg-primary px-3 py-1.5 text-white disabled:opacity-50"
            disabled={busy}>{submitLabel}</button
          >
        </div>
      </form>
    </Dialog.Content>
  </Dialog.Portal>
</Dialog.Root>
