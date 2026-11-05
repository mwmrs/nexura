/**
 * The JSON Schema subset of plugin and theme settings (SPEC §10.3, §12): an object of flat
 * boolean, integer and string properties. The server validates again; this only builds the form.
 */

export type SettingValue = boolean | number | string;

export interface SettingField {
  name: string;
  type: 'boolean' | 'integer' | 'string';
  label: string;
  description?: string;
  options?: string[];
  minimum?: number;
  maximum?: number;
  maxLength?: number;
  required: boolean;
  default?: SettingValue;
}

type Json = Record<string, unknown>;

function isObject(value: unknown): value is Json {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** The form fields of a schema in its order; properties of unsupported types are left out. */
export function fieldsOf(schema: unknown): SettingField[] {
  if (!isObject(schema) || !isObject(schema.properties)) {
    return [];
  }
  const required = Array.isArray(schema.required) ? schema.required : [];
  const fields: SettingField[] = [];
  for (const [name, raw] of Object.entries(schema.properties)) {
    if (
      !isObject(raw) ||
      (raw.type !== 'boolean' && raw.type !== 'integer' && raw.type !== 'string')
    ) {
      continue;
    }
    const field: SettingField = {
      name,
      type: raw.type,
      label: typeof raw.title === 'string' ? raw.title : name,
      required: required.includes(name),
    };
    if (typeof raw.description === 'string') field.description = raw.description;
    if (Array.isArray(raw.enum)) field.options = raw.enum.map(String);
    if (typeof raw.minimum === 'number') field.minimum = raw.minimum;
    if (typeof raw.maximum === 'number') field.maximum = raw.maximum;
    if (typeof raw.maxLength === 'number') field.maxLength = raw.maxLength;
    if (['boolean', 'number', 'string'].includes(typeof raw.default)) {
      field.default = raw.default as SettingValue;
    }
    fields.push(field);
  }
  return fields;
}

/** Form values from the stored settings, falling back to the defaults. */
export function formValues(
  fields: SettingField[],
  settings: Record<string, unknown> | undefined,
): Record<string, SettingValue | null> {
  const values: Record<string, SettingValue | null> = {};
  for (const field of fields) {
    const stored = settings?.[field.name];
    const value = ['boolean', 'number', 'string'].includes(typeof stored)
      ? (stored as SettingValue)
      : field.default;
    values[field.name] =
      value ?? (field.type === 'boolean' ? false : field.type === 'string' ? '' : null);
  }
  return values;
}

/** The settings to send: empty optional values are left out, so the server applies the defaults. */
export function settingsFrom(
  fields: SettingField[],
  values: Record<string, SettingValue | null>,
): Record<string, SettingValue> {
  const settings: Record<string, SettingValue> = {};
  for (const field of fields) {
    const value = values[field.name];
    if (value === null || value === undefined || (value === '' && field.type !== 'string')) {
      continue;
    }
    if (field.type === 'integer') {
      const number = typeof value === 'number' ? value : Number(String(value).trim());
      // Not a number: sent as it is, so the server names the field.
      settings[field.name] = Number.isNaN(number) ? String(value) : number;
    } else if (field.type === 'string') {
      if (value === '' && !field.required && field.default === undefined) {
        continue;
      }
      settings[field.name] = String(value);
    } else {
      settings[field.name] = Boolean(value);
    }
  }
  return settings;
}
