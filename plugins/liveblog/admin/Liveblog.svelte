<script lang="ts">
    import { api } from '$admin/api/client';
    import { send } from '$admin/api/problem';
    import type { components } from '$admin/api/schema';
    import { dateTime, idParam } from '$admin/format';
    import { t } from '$admin/i18n';
    import { Resource } from '$admin/resource.svelte';
    import { BASE, type Router } from '$admin/router.svelte';
    import Alert from '$admin/ui/Alert.svelte';
    import ConfirmDialog from '$admin/ui/ConfirmDialog.svelte';
    import { TEXT, entryInput, failure, length } from './liveblog';

    type Summary = components['schemas']['BlogSummary'];
    type Detail = components['schemas']['BlogDetail'];
    type Entry = components['schemas']['EntryItem'];

    let { router }: { router: Router } = $props();

    const blogId = $derived(idParam(router.query.get('id')));

    const blogs = new Resource<Summary[]>();
    const blog = new Resource<Detail>();
    let reloads = $state(0);
    let draft = $state('');
    let draftTitle = $state('');
    let draftLabel = $state('');
    let busy = $state(false);
    let message = $state('');
    let error = $state('');
    let editing = $state<number | null>(null);
    let editText = $state('');
    let editTitle = $state('');
    let editLabel = $state('');
    let deleting = $state<Entry | null>(null);
    let deleteOpen = $state(false);
    let closeOpen = $state(false);

    $effect(() => {
        const id = blogId;
        void reloads;
        if (id === undefined) {
            void blogs.load(() => api.GET('/api/v1/plugins/liveblog/blogs'));
        } else {
            void blog.load(() =>
                api.GET('/api/v1/plugins/liveblog/blogs/{contentId}', {
                    params: { path: { contentId: id } },
                }),
            );
        }
    });

    $effect(() => {
        void blogId;
        draft = '';
        draftTitle = '';
        draftLabel = '';
        editing = null;
        message = '';
        error = '';
    });

    const current = $derived(blogId === undefined ? null : blog.value);
    const max = $derived(current?.maxLength ?? 0);
    const used = $derived(length(draft));
    const tooLong = $derived(max > 0 && used > max);
    const labels = $derived(current?.labels ?? []);

    /** Whether the label puts the entry into "Das Wichtigste in Kürze", where it needs a title. */
    function untitledHighlight(label: string, title: string): boolean {
        return (
            label !== '' && (current?.highlightLabels ?? []).includes(label) && title.trim() === ''
        );
    }

    function outcome(ok: boolean, status: number, done: string) {
        message = ok ? done : '';
        error = ok ? '' : failure(status);
        reloads++;
    }

    async function post(event?: SubmitEvent) {
        event?.preventDefault();
        if (!current || busy || used === 0 || tooLong) {
            return;
        }
        busy = true;
        const result = await send(
            api.POST('/api/v1/plugins/liveblog/blogs/{contentId}/entries', {
                params: { path: { contentId: current.id } },
                body: entryInput(draft, draftTitle, draftLabel),
            }),
        );
        busy = false;
        if (result.ok) {
            draft = '';
            draftTitle = '';
            draftLabel = '';
        }
        outcome(result.ok, result.ok ? 201 : result.problem.status, TEXT.posted);
    }

    function keydown(event: KeyboardEvent) {
        if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
            void post();
        }
    }

    function startEdit(entry: Entry) {
        editing = entry.id;
        editText = entry.body;
        editTitle = entry.title ?? '';
        editLabel = entry.label ?? '';
    }

    async function save(entry: Entry) {
        if (!current || busy) {
            return;
        }
        busy = true;
        const result = await send(
            api.PUT('/api/v1/plugins/liveblog/blogs/{contentId}/entries/{entryId}', {
                params: { path: { contentId: current.id, entryId: entry.id } },
                body: entryInput(editText, editTitle, editLabel),
            }),
        );
        busy = false;
        if (result.ok) {
            editing = null;
        }
        outcome(result.ok, result.ok ? 200 : result.problem.status, TEXT.saved);
    }

    function askDelete(entry: Entry) {
        deleting = entry;
        deleteOpen = true;
    }

    async function remove() {
        if (!current || !deleting) {
            return;
        }
        const result = await send(
            api.DELETE('/api/v1/plugins/liveblog/blogs/{contentId}/entries/{entryId}', {
                params: { path: { contentId: current.id, entryId: deleting.id } },
            }),
        );
        deleting = null;
        outcome(result.ok, result.ok ? 200 : result.problem.status, TEXT.deleted);
    }

    async function setClosed(closed: boolean) {
        if (!current) {
            return;
        }
        busy = true;
        const result = await send(
            api.PUT('/api/v1/plugins/liveblog/blogs/{contentId}/closed', {
                params: { path: { contentId: current.id } },
                body: { closed },
            }),
        );
        busy = false;
        outcome(
            result.ok,
            result.ok ? 200 : result.problem.status,
            closed ? TEXT.closedDone : TEXT.reopenedDone,
        );
    }

    function loadError(): string {
        return (blogId === undefined ? blogs.failed : blog.failed) ? t('common.loadFailed') : '';
    }
</script>

{#if blogId === undefined}
    <h1 class="mb-2 text-2xl font-semibold">{TEXT.title}</h1>
    <p class="mb-4 text-gray-700">{TEXT.intro}</p>
    <Alert message={loadError()} />
    {#if blogs.value}
        <ul class="space-y-3">
            {#each blogs.value as item (item.id)}
                <li>
                    <a
                        class="block rounded border border-gray-200 bg-white p-4 hover:border-primary"
                        href={router.hrefWith({ id: String(item.id) })}
                    >
                        <span class="block font-semibold break-words">{item.title}</span>
                        <span class="text-sm text-gray-600">
                            {TEXT.entries(item.entryCount)}
                            {#if item.lastEntryAt}· {dateTime(item.lastEntryAt)}{/if}
                            {#if item.closed}
                                · <span class="font-semibold">{TEXT.closed}</span>
                            {/if}
                        </span>
                    </a>
                </li>
            {:else}
                <li class="text-gray-600">{TEXT.none}</li>
            {/each}
        </ul>
    {:else if !blogs.failed}
        <p aria-busy="true">{t('app.loading')}</p>
    {/if}
{:else}
    <p class="mb-2">
        <a class="text-primary hover:underline" href={router.hrefWith({ id: null })}>
            ← {TEXT.back}
        </a>
    </p>
    <Alert message={loadError()} />
    {#if current}
        <div class="mx-auto max-w-2xl">
            <h1 class="mb-1 text-2xl font-semibold break-words">{current.title}</h1>
            <p class="mb-4 flex flex-wrap gap-x-4 gap-y-1 text-sm">
                {#if current.closed}<span class="font-semibold">{TEXT.closed}</span>{/if}
                <a class="text-primary hover:underline" href={current.url}>{TEXT.view}</a>
                <a class="text-primary hover:underline" href="{BASE}/posts/{current.id}">
                    {TEXT.edit}
                </a>
            </p>
            {#if current.status !== 'published'}
                <p class="mb-4 rounded border border-amber-300 bg-amber-50 p-3 text-sm">
                    {TEXT.notLive}
                </p>
            {/if}

            <Alert kind="success" {message} />
            <Alert message={error} />

            {#if current.closed}
                <p class="mb-4 text-gray-700">{TEXT.closedHint}</p>
            {:else}
                <form class="mb-6 flex flex-col gap-2" onsubmit={post}>
                    <div class="flex flex-col gap-2 sm:flex-row">
                        <div class="flex grow flex-col gap-1">
                            <label for="liveblog-title" class="font-semibold">
                                {TEXT.entryTitle}
                            </label>
                            <input
                                id="liveblog-title"
                                type="text"
                                maxlength="200"
                                class="w-full rounded border border-gray-300 p-2 text-base"
                                bind:value={draftTitle}
                            />
                        </div>
                        <div class="flex flex-col gap-1">
                            <label for="liveblog-label" class="font-semibold">{TEXT.label}</label>
                            <select
                                id="liveblog-label"
                                class="rounded border border-gray-300 p-2 text-base"
                                bind:value={draftLabel}
                            >
                                <option value="">{TEXT.noLabel}</option>
                                {#each labels as label (label)}
                                    <option value={label}>{label}</option>
                                {/each}
                            </select>
                        </div>
                    </div>
                    {#if untitledHighlight(draftLabel, draftTitle)}
                        <p class="text-sm text-amber-800">{TEXT.highlightNeedsTitle}</p>
                    {/if}
                    <label for="liveblog-text" class="font-semibold">{TEXT.newEntry}</label>
                    <textarea
                        id="liveblog-text"
                        class="min-h-36 w-full rounded border border-gray-300 p-3 text-base"
                        placeholder={TEXT.placeholder}
                        aria-describedby="liveblog-hint"
                        bind:value={draft}
                        onkeydown={keydown}></textarea>
                    <p
                        id="liveblog-hint"
                        class="flex flex-wrap justify-between gap-2 text-sm text-gray-600"
                    >
                        <span>{TEXT.shortcut} {TEXT.markup}</span>
                        <span class:text-red-700={tooLong}>
                            {tooLong ? TEXT.tooLong(max) : TEXT.length(used, max)}
                        </span>
                    </p>
                    <button
                        type="submit"
                        class="w-full rounded bg-primary px-4 py-3 text-lg font-semibold text-white disabled:opacity-50 sm:w-auto sm:self-end"
                        disabled={busy || used === 0 || tooLong}
                    >
                        {busy ? TEXT.sending : TEXT.send}
                    </button>
                </form>
            {/if}

            <h2 class="mb-3 text-lg font-semibold">{TEXT.recent}</h2>
            <ul class="mb-6 space-y-3">
                {#each current.entries as entry (entry.id)}
                    <li class="rounded border border-gray-200 bg-white p-4">
                        <p class="mb-2 text-sm text-gray-600">
                            <span class="font-medium text-gray-900">
                                {dateTime(entry.createdAt)}
                            </span>
                            · {entry.authorName}
                            {#if entry.updatedAt}· {TEXT.edited}{/if}
                            {#if entry.label}
                                · <span class="font-semibold text-gray-900">{entry.label}</span>
                            {/if}
                        </p>
                        {#if editing === entry.id}
                            <div class="mb-2 flex flex-col gap-2 sm:flex-row">
                                <label class="sr-only" for="liveblog-edit-title-{entry.id}">
                                    {TEXT.entryTitle}
                                </label>
                                <input
                                    id="liveblog-edit-title-{entry.id}"
                                    type="text"
                                    maxlength="200"
                                    placeholder={TEXT.entryTitle}
                                    class="w-full grow rounded border border-gray-300 p-2 text-base"
                                    bind:value={editTitle}
                                />
                                <label class="sr-only" for="liveblog-edit-label-{entry.id}">
                                    {TEXT.label}
                                </label>
                                <select
                                    id="liveblog-edit-label-{entry.id}"
                                    class="rounded border border-gray-300 p-2 text-base"
                                    bind:value={editLabel}
                                >
                                    <option value="">{TEXT.noLabel}</option>
                                    {#each labels as label (label)}
                                        <option value={label}>{label}</option>
                                    {/each}
                                    {#if entry.label && !labels.includes(entry.label)}
                                        <option value={entry.label}>{entry.label}</option>
                                    {/if}
                                </select>
                            </div>
                            {#if untitledHighlight(editLabel, editTitle)}
                                <p class="mb-2 text-sm text-amber-800">
                                    {TEXT.highlightNeedsTitle}
                                </p>
                            {/if}
                            <label class="sr-only" for="liveblog-edit-{entry.id}">
                                {TEXT.editEntry}
                            </label>
                            <textarea
                                id="liveblog-edit-{entry.id}"
                                class="mb-2 min-h-28 w-full rounded border border-gray-300 p-3 text-base"
                                bind:value={editText}></textarea>
                            <div class="flex flex-wrap gap-3">
                                <button
                                    type="button"
                                    class="rounded bg-primary px-3 py-2 text-white disabled:opacity-50"
                                    disabled={busy || length(editText) === 0}
                                    onclick={() => save(entry)}
                                >
                                    {TEXT.save}
                                </button>
                                <button
                                    type="button"
                                    class="rounded border border-gray-300 px-3 py-2"
                                    onclick={() => (editing = null)}
                                >
                                    {TEXT.cancel}
                                </button>
                            </div>
                        {:else}
                            {#if entry.title}
                                <p class="mb-1 font-semibold break-words">{entry.title}</p>
                            {/if}
                            <p class="mb-3 break-words whitespace-pre-line">{entry.body}</p>
                            <div class="flex flex-wrap gap-4">
                                <button
                                    type="button"
                                    class="py-1 text-primary hover:underline disabled:opacity-50"
                                    disabled={busy}
                                    onclick={() => startEdit(entry)}
                                >
                                    {TEXT.editEntry}
                                </button>
                                <button
                                    type="button"
                                    class="py-1 text-red-700 hover:underline disabled:opacity-50"
                                    disabled={busy}
                                    onclick={() => askDelete(entry)}
                                >
                                    {TEXT.deleteEntry}
                                </button>
                            </div>
                        {/if}
                    </li>
                {:else}
                    <li class="text-gray-600">{TEXT.noEntries}</li>
                {/each}
            </ul>

            {#if current.closed}
                <button
                    type="button"
                    class="rounded border border-gray-300 px-4 py-2 disabled:opacity-50"
                    disabled={busy}
                    onclick={() => setClosed(false)}
                >
                    {TEXT.reopen}
                </button>
            {:else}
                <button
                    type="button"
                    class="rounded border border-red-300 px-4 py-2 text-red-700 disabled:opacity-50"
                    disabled={busy}
                    onclick={() => (closeOpen = true)}
                >
                    {TEXT.close}
                </button>
            {/if}
        </div>
    {:else if !blog.failed}
        <p aria-busy="true">{t('app.loading')}</p>
    {/if}
{/if}

<ConfirmDialog
    bind:open={deleteOpen}
    title={TEXT.deleteConfirm}
    text={TEXT.deleteHint}
    confirmLabel={TEXT.deleteEntry}
    onconfirm={remove}
/>
<ConfirmDialog
    bind:open={closeOpen}
    title={TEXT.closeConfirm}
    text={TEXT.closeHint}
    confirmLabel={TEXT.close}
    onconfirm={() => setClosed(true)}
/>
