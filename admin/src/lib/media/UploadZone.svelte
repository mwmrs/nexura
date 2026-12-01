<script lang="ts">
  import { t } from '../i18n';
  import { uploadFiles, type MediaVisibility, type UploadOutcome } from './media';

  // Upload by drag and drop or file dialog (SPEC §15). Files go up one after another; each
  // gets its line with the outcome; large ones show their progress and can be aborted.

  let {
    visibility = $bindable('protected'),
    accept,
    hint,
    onuploaded,
  }: {
    /** Visibility of new media; the user can change it here. */
    visibility?: MediaVisibility;
    accept: string;
    hint: string;
    onuploaded: (outcomes: UploadOutcome[]) => void;
  } = $props();

  type Line = {
    name: string;
    state: 'waiting' | 'uploading' | UploadOutcome['status'];
    message?: string;
    /** Only for files that go up in parts. */
    percent?: number;
    abort?: () => void;
  };

  let lines = $state<Line[]>([]);
  let busy = $state(false);
  let dragging = $state(false);
  const id = $props.id();

  async function upload(files: File[]) {
    if (busy || files.length === 0) {
      return;
    }
    busy = true;
    lines = files.map((file) => ({ name: file.name, state: 'waiting' }));
    lines[0]!.state = 'uploading';
    try {
      const outcomes = await uploadFiles(
        files,
        visibility,
        (outcome, index) => {
          lines[index] = {
            name: outcome.file.name,
            state: outcome.status,
            message: outcome.status === 'failed' ? outcome.message : undefined,
          };
          if (index + 1 < lines.length) {
            lines[index + 1]!.state = 'uploading';
          }
        },
        (percent, index, abort) => {
          lines[index]!.percent = percent;
          lines[index]!.abort = abort;
        },
      );
      onuploaded(outcomes);
    } finally {
      busy = false;
    }
  }

  function drop(event: DragEvent) {
    event.preventDefault();
    dragging = false;
    void upload([...(event.dataTransfer?.files ?? [])]);
  }

  function choose(event: Event) {
    const input = event.currentTarget as HTMLInputElement;
    void upload([...(input.files ?? [])]);
    input.value = '';
  }

  const STATES: Record<
    Line['state'],
    'media.waiting' | 'media.uploading' | 'media.created' | 'media.existing' | null
  > = {
    waiting: 'media.waiting',
    uploading: 'media.uploading',
    created: 'media.created',
    existing: 'media.existing',
    failed: null,
  };
</script>

<section
  class="rounded border-2 border-dashed p-4"
  class:border-gray-300={!dragging}
  class:border-primary={dragging}
  class:bg-blue-50={dragging}
  aria-labelledby="{id}-title"
  ondragover={(event) => {
    event.preventDefault();
    dragging = true;
  }}
  ondragleave={() => (dragging = false)}
  ondrop={drop}
>
  <h2 id="{id}-title" class="sr-only">{t('media.upload')}</h2>
  <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
    <p>
      {t('media.drop')}
      <label class="cursor-pointer text-primary underline">
        {t('media.chooseFiles')}
        <input type="file" class="sr-only" multiple {accept} disabled={busy} onchange={choose} />
      </label>
    </p>
    <label class="flex items-center gap-2 text-sm">
      {t('media.uploadVisibility')}
      <select
        class="rounded border border-gray-300 px-2 py-1"
        bind:value={visibility}
        disabled={busy}
      >
        <option value="public">{t('media.public')}</option>
        <option value="protected">{t('media.protected')}</option>
      </select>
    </label>
  </div>
  <p class="mt-1 text-sm text-gray-600">{hint}</p>
  {#if lines.length > 0}
    <ul class="mt-2 space-y-0.5 text-sm" aria-live="polite">
      {#each lines as line, i (i)}
        <li class:text-red-700={line.state === 'failed'}>
          <span class="font-medium">{line.name}</span>:
          {#if line.state === 'failed'}
            {line.message}
          {:else if line.percent === 100}
            {t('media.processing')}
          {:else}
            {t(STATES[line.state]!)}
            {#if line.percent !== undefined}
              <!-- Not announced on every step: the list is a live region. -->
              <span aria-live="off" class="inline-flex items-center gap-2 align-middle">
                <progress max="100" value={line.percent} aria-label={line.name}></progress>
                <span aria-hidden="true">{line.percent} %</span>
                <button type="button" class="text-primary underline" onclick={() => line.abort?.()}>
                  {t('media.abort')}
                </button>
              </span>
            {/if}
          {/if}
        </li>
      {/each}
    </ul>
  {/if}
</section>
