<script lang="ts">
  let { message, kind = 'error' }: { message: string; kind?: 'error' | 'success' } = $props();
</script>

{#if message}
  <p
    role={kind === 'error' ? 'alert' : 'status'}
    class="mb-4 rounded border px-3 py-2"
    class:border-red-300={kind === 'error'}
    class:bg-red-50={kind === 'error'}
    class:text-red-800={kind === 'error'}
    class:border-green-300={kind === 'success'}
    class:bg-green-50={kind === 'success'}
    class:text-green-800={kind === 'success'}
  >
    {message}
  </p>
{/if}
