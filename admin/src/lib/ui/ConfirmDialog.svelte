<script lang="ts">
  import { AlertDialog } from 'bits-ui';
  import { t } from '../i18n';

  let {
    open = $bindable(false),
    title,
    text = '',
    confirmLabel,
    onconfirm,
  }: {
    open?: boolean;
    title: string;
    text?: string;
    confirmLabel: string;
    /** Runs the action; the dialog closes afterwards, the page shows the outcome. */
    onconfirm: () => Promise<void> | void;
  } = $props();

  let busy = $state(false);

  async function confirm() {
    busy = true;
    try {
      await onconfirm();
    } finally {
      busy = false;
      open = false;
    }
  }
</script>

<AlertDialog.Root bind:open>
  <AlertDialog.Portal>
    <AlertDialog.Overlay class="fixed inset-0 z-40 bg-black/40" />
    <AlertDialog.Content
      class="fixed top-1/2 left-1/2 z-50 w-[calc(100%-2rem)] max-w-md -translate-x-1/2 -translate-y-1/2 rounded bg-white p-6 shadow-lg"
    >
      <AlertDialog.Title class="mb-2 text-lg font-semibold">{title}</AlertDialog.Title>
      {#if text}
        <AlertDialog.Description class="mb-4">{text}</AlertDialog.Description>
      {/if}
      <div class="flex justify-end gap-2">
        <AlertDialog.Cancel class="rounded px-3 py-1.5 hover:bg-gray-100"
          >{t('common.cancel')}</AlertDialog.Cancel
        >
        <button
          type="button"
          class="rounded bg-red-700 px-3 py-1.5 text-white hover:bg-red-800 disabled:opacity-50"
          disabled={busy}
          onclick={confirm}>{confirmLabel}</button
        >
      </div>
    </AlertDialog.Content>
  </AlertDialog.Portal>
</AlertDialog.Root>
