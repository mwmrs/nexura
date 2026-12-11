<script lang="ts">
    import { api } from '$admin/api/client';
    import type { components } from '$admin/api/schema';
    import { Resource } from '$admin/resource.svelte';
    import { BASE } from '$admin/router.svelte';
    import { TEXT } from './liveblog';

    type Summary = components['schemas']['BlogSummary'];

    const list = new Resource<Summary[]>();

    $effect(() => {
        void list.load(() => api.GET('/api/v1/plugins/liveblog/blogs'));
    });
</script>

<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby="tile-liveblog">
    <h2 id="tile-liveblog" class="mb-1 text-lg font-semibold">{TEXT.tileTitle}</h2>
    {#if list.value}
        <p class="mb-2">{TEXT.tileOpen(list.value.filter((blog) => !blog.closed).length)}</p>
    {/if}
    <a class="text-primary hover:underline" href="{BASE}/plugin/liveblog/post">{TEXT.tileLink}</a>
</section>
