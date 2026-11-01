<script lang="ts">
  import type { Snippet } from 'svelte';

  let {
    id,
    label,
    error = '',
    hint = '',
    children,
  }: { id: string; label: string; error?: string; hint?: string; children: Snippet } = $props();
</script>

<div class="mb-4">
  <label for={id} class="mb-1 block font-medium">{label}</label>
  {@render children()}
  {#if hint}
    <p id="{id}-hint" class="mt-1 text-sm text-gray-600">{hint}</p>
  {/if}
  {#if error}
    <p id="{id}-error" class="mt-1 text-sm text-red-700">{label} {error}</p>
  {/if}
</div>
