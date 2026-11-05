<script lang="ts">
  import Field from '../ui/Field.svelte';
  import type { SettingField, SettingValue } from './schema';

  /**
   * Inputs for settings described by a schema (SPEC §10.4, §12); `errors` by setting name.
   * Used for plugin settings and, from M6.2, theme settings.
   */
  let {
    fields,
    values = $bindable(),
    errors = {},
    idPrefix,
  }: {
    fields: SettingField[];
    values: Record<string, SettingValue | null>;
    errors?: Record<string, string>;
    idPrefix: string;
  } = $props();
</script>

{#each fields as field (field.name)}
  {@const id = `${idPrefix}-${field.name}`}
  {#if field.type === 'boolean'}
    <div class="mb-4">
      <label class="flex items-center gap-2 font-medium">
        <input
          {id}
          type="checkbox"
          checked={values[field.name] === true}
          onchange={(event) => (values[field.name] = event.currentTarget.checked)}
          aria-describedby={field.description ? `${id}-hint` : undefined}
        />
        {field.label}
      </label>
      {#if field.description}
        <p id="{id}-hint" class="mt-1 text-sm text-gray-600">{field.description}</p>
      {/if}
      {#if errors[field.name]}
        <p class="mt-1 text-sm text-red-700">{field.label} {errors[field.name]}</p>
      {/if}
    </div>
  {:else}
    <Field {id} label={field.label} hint={field.description ?? ''} error={errors[field.name] ?? ''}>
      {#if field.options}
        <select
          {id}
          class="w-full rounded border border-gray-300 px-2 py-1.5"
          value={String(values[field.name] ?? '')}
          onchange={(event) => (values[field.name] = event.currentTarget.value)}
          aria-invalid={errors[field.name] ? 'true' : undefined}
        >
          {#each field.options as option (option)}
            <option value={option}>{option}</option>
          {/each}
        </select>
      {:else if field.type === 'integer'}
        <input
          {id}
          type="number"
          step="1"
          min={field.minimum}
          max={field.maximum}
          class="w-full rounded border border-gray-300 px-2 py-1.5"
          value={values[field.name] ?? ''}
          oninput={(event) => (values[field.name] = event.currentTarget.value)}
          required={field.required}
          aria-invalid={errors[field.name] ? 'true' : undefined}
        />
      {:else}
        <input
          {id}
          type="text"
          maxlength={field.maxLength}
          class="w-full rounded border border-gray-300 px-2 py-1.5"
          value={values[field.name] ?? ''}
          oninput={(event) => (values[field.name] = event.currentTarget.value)}
          required={field.required}
          aria-invalid={errors[field.name] ? 'true' : undefined}
        />
      {/if}
    </Field>
  {/if}
{/each}
