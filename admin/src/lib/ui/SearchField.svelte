<script lang="ts">
  import { t } from '../i18n';

  let {
    value,
    onsearch,
    label = t('common.search'),
    delay = 300,
  }: {
    value: string;
    onsearch: (value: string) => void;
    label?: string;
    delay?: number;
  } = $props();

  let timer: ReturnType<typeof setTimeout> | undefined;

  function input(event: Event) {
    const text = (event.currentTarget as HTMLInputElement).value;
    clearTimeout(timer);
    timer = setTimeout(() => onsearch(text.trim()), delay);
  }
</script>

<input
  type="search"
  aria-label={label}
  placeholder={label}
  {value}
  oninput={input}
  class="rounded border border-gray-300 px-3 py-1.5"
/>
