<script lang="ts">
    import { api } from '$admin/api/client';
    import type { components } from '$admin/api/schema';
    import { Resource } from '$admin/resource.svelte';
    import { BASE } from '$admin/router.svelte';
    import { TEXT } from './moderation';

    type Page = components['schemas']['CommentPage'];

    const list = new Resource<Page>();

    $effect(() => {
        void list.load(() =>
            api.GET('/api/v1/plugins/comments/moderation', {
                params: { query: { status: 'pending', page: 1 } },
            }),
        );
    });
</script>

<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="tile-comments">
    <h2 id="tile-comments" class="mb-1 text-lg font-semibold">{TEXT.tileTitle}</h2>
    {#if list.value}
        <p class="mb-2">{TEXT.tileWaiting(list.value.counts.pending ?? 0)}</p>
    {/if}
    <a class="text-primary hover:underline" href="{BASE}/plugin/comments/moderation"
        >{TEXT.tileLink}</a
    >
</section>
