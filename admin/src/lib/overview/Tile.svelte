<script lang="ts">
  import type { Snippet } from 'svelte';

  let { title, id, children }: { title: string; id: string; children: Snippet } = $props();
</script>

<!-- Same frame as the plugin tiles (e.g. the comments' ModerationTile). -->
<section class="rounded border border-gray-200 bg-white p-4" aria-labelledby={id}>
  <h2 {id} class="mb-2 text-lg font-semibold">{title}</h2>
  {@render children()}
</section>
