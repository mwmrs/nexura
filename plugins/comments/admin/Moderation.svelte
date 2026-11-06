<script lang="ts">
    import { api } from '$admin/api/client';
    import { send } from '$admin/api/problem';
    import type { components } from '$admin/api/schema';
    import { runBulk } from '$admin/bulk';
    import { dateTime, idParam, oneOf } from '$admin/format';
    import { t } from '$admin/i18n';
    import { Resource } from '$admin/resource.svelte';
    import { BASE, type Router } from '$admin/router.svelte';
    import Alert from '$admin/ui/Alert.svelte';
    import ConfirmDialog from '$admin/ui/ConfirmDialog.svelte';
    import Pagination from '$admin/ui/Pagination.svelte';
    import { ACTIONS, STATUSES, TEXT, type Status } from './moderation';

    type Item = components['schemas']['CommentItem'];
    type Page = components['schemas']['CommentPage'];

    let { router }: { router: Router } = $props();

    const status = $derived(oneOf(router.query.get('status'), STATUSES) ?? 'pending');
    const pageNo = $derived(idParam(router.query.get('page')) ?? 1);

    const list = new Resource<Page>();
    let reloads = $state(0);
    let selected = $state<number[]>([]);
    let busy = $state(false);
    let message = $state('');
    let error = $state('');
    let deleting = $state<Item[]>([]);
    let confirmOpen = $state(false);

    $effect(() => {
        const current = status;
        const page = pageNo;
        void reloads;
        selected = [];
        void list.load(() =>
            api.GET('/api/v1/plugins/comments/moderation', {
                params: { query: { status: current, page } },
            }),
        );
    });

    const items = $derived(list.value?.items ?? []);
    const allSelected = $derived(items.length > 0 && selected.length === items.length);
    const actions = $derived(ACTIONS[status]);
    const canDelete = $derived(
        (list.value?.canDelete ?? false) && (status === 'spam' || status === 'trash'),
    );

    function name(item: Item): string {
        return TEXT.commentBy(item.authorName);
    }

    function editorHref(item: Item): string {
        return `${BASE}/${item.contentType === 'page' ? 'pages' : 'posts'}/${item.contentId}`;
    }

    function toggleAll() {
        selected = allSelected ? [] : items.map((item) => item.id);
    }

    async function move(targets: Item[], to: Status) {
        busy = true;
        const result = await runBulk(targets, name, (item) =>
            send(
                api.PUT('/api/v1/plugins/comments/moderation/{id}', {
                    params: { path: { id: item.id } },
                    body: { status: to },
                }),
            ),
        );
        busy = false;
        report(
            result.done,
            result.failed.map((f) => `${f.name}: ${f.reason}`),
        );
    }

    function askDelete(targets: Item[]) {
        deleting = targets;
        confirmOpen = true;
    }

    async function remove() {
        busy = true;
        const result = await runBulk(deleting, name, (item) =>
            send(
                api.DELETE('/api/v1/plugins/comments/moderation/{id}', {
                    params: { path: { id: item.id } },
                }),
            ),
        );
        busy = false;
        report(
            result.done,
            result.failed.map((f) => `${f.name}: ${f.reason}`),
        );
    }

    function report(done: number, failed: string[]) {
        message = done > 0 ? TEXT.done(done) : '';
        error = failed.length > 0 ? failed.join(' · ') : '';
        reloads++;
    }

    function selection(): Item[] {
        return items.filter((item) => selected.includes(item.id));
    }

    function loadError(): string {
        return list.failed ? t('common.loadFailed') : '';
    }
</script>

<h1 class="mb-2 text-2xl font-semibold">{TEXT.title}</h1>
<p class="mb-4 text-gray-700">{TEXT.intro}</p>

<nav aria-label={TEXT.statusNav} class="mb-4 flex flex-wrap gap-2 border-b border-gray-200">
    {#each STATUSES as s (s)}
        <a
            href={router.hrefWith({ status: s === 'pending' ? null : s })}
            class="-mb-px border-b-2 px-3 py-2"
            class:border-primary={s === status}
            class:font-semibold={s === status}
            class:border-transparent={s !== status}
            aria-current={s === status ? 'page' : undefined}
            >{TEXT.status[s]}
            <span class="rounded bg-gray-100 px-1.5 text-sm text-gray-700"
                >{list.value?.counts[s] ?? 0}</span
            ></a
        >
    {/each}
</nav>

<Alert kind="success" {message} />
<Alert message={error} />
<Alert message={loadError()} />

{#if list.value}
    {#if items.length > 0}
        <div class="mb-3 flex flex-wrap items-center gap-2">
            <label class="flex items-center gap-2">
                <input type="checkbox" checked={allSelected} onchange={toggleAll} />
                {TEXT.selectAll}
            </label>
            {#each actions as action (action.to)}
                <button
                    type="button"
                    class="rounded border border-gray-300 px-3 py-1 disabled:opacity-50"
                    disabled={busy || selected.length === 0}
                    onclick={() => move(selection(), action.to)}
                    >{action.label} ({selected.length})</button
                >
            {/each}
            {#if canDelete}
                <button
                    type="button"
                    class="rounded border border-red-300 px-3 py-1 text-red-700 disabled:opacity-50"
                    disabled={busy || selected.length === 0}
                    onclick={() => askDelete(selection())}
                    >{TEXT.deleteForever} ({selected.length})</button
                >
            {/if}
        </div>
    {/if}

    <ul class="space-y-3">
        {#each items as item (item.id)}
            <li class="rounded border border-gray-200 bg-white p-4">
                <div class="mb-2 flex flex-wrap items-start gap-3">
                    <input
                        type="checkbox"
                        class="mt-1"
                        aria-label={TEXT.select(item.authorName)}
                        value={item.id}
                        bind:group={selected}
                    />
                    <div class="min-w-0 flex-1">
                        <p class="text-sm text-gray-600">
                            <span class="font-medium text-gray-900">{item.authorName}</span>
                            · {dateTime(item.createdAt)}
                            {#if item.parentId}· {TEXT.reply}{/if}
                        </p>
                        <p class="text-sm text-gray-600">
                            {TEXT.on}
                            <a class="text-primary hover:underline" href={editorHref(item)}
                                >{item.contentTitle}</a
                            >
                        </p>
                    </div>
                </div>
                <p class="mb-3 break-words whitespace-pre-line">{item.body}</p>
                <div class="flex flex-wrap gap-3">
                    {#each actions as action (action.to)}
                        <button
                            type="button"
                            class="text-primary hover:underline disabled:opacity-50"
                            disabled={busy}
                            aria-label="{action.label}: {name(item)}"
                            onclick={() => move([item], action.to)}>{action.label}</button
                        >
                    {/each}
                    {#if canDelete}
                        <button
                            type="button"
                            class="text-red-700 hover:underline disabled:opacity-50"
                            disabled={busy}
                            aria-label="{TEXT.deleteForever}: {name(item)}"
                            onclick={() => askDelete([item])}>{TEXT.deleteForever}</button
                        >
                    {/if}
                </div>
            </li>
        {:else}
            <li class="text-gray-600">{TEXT.empty[status]}</li>
        {/each}
    </ul>
    <Pagination
        {router}
        total={list.value.total}
        page={list.value.page}
        size={list.value.pageSize}
    />
{:else if !list.failed}
    <p aria-busy="true">{t('app.loading')}</p>
{/if}

<ConfirmDialog
    bind:open={confirmOpen}
    title={TEXT.deleteConfirm(deleting.length)}
    text={TEXT.deleteHint}
    confirmLabel={TEXT.deleteForever}
    onconfirm={remove}
/>
