import { describe, expect, it } from 'vitest';
import { fieldsOf, formValues, settingsFrom } from './schema';

const schema = {
  type: 'object',
  required: ['name'],
  properties: {
    name: { type: 'string', title: 'Name', maxLength: 20 },
    count: { type: 'integer', title: 'Anzahl', minimum: 1, maximum: 9, default: 3 },
    style: { type: 'string', enum: ['list', 'cards'], default: 'list' },
    show: { type: 'boolean', default: true, description: 'Zeigen?' },
    nested: { type: 'object' },
  },
  additionalProperties: false,
};

describe('settings schema', () => {
  it('turns supported properties into fields', () => {
    const fields = fieldsOf(schema);
    expect(fields.map((f) => f.name)).toEqual(['name', 'count', 'style', 'show']);
    expect(fields[0]).toMatchObject({ label: 'Name', required: true, maxLength: 20 });
    expect(fields[1]).toMatchObject({ type: 'integer', minimum: 1, maximum: 9, default: 3 });
    expect(fields[2]).toMatchObject({ label: 'style', options: ['list', 'cards'] });
    expect(fields[3]).toMatchObject({ description: 'Zeigen?', required: false });
    expect(fieldsOf(null)).toEqual([]);
  });

  it('fills values from settings, then defaults', () => {
    const fields = fieldsOf(schema);
    expect(formValues(fields, { count: 7 })).toEqual({
      name: '',
      count: 7,
      style: 'list',
      show: true,
    });
  });

  it('sends numbers as numbers and leaves out empty optional values', () => {
    const fields = fieldsOf(schema);
    expect(settingsFrom(fields, { name: 'x', count: '5', style: 'cards', show: false })).toEqual({
      name: 'x',
      count: 5,
      style: 'cards',
      show: false,
    });
    expect(settingsFrom(fields, { name: '', count: '', style: 'list', show: true })).toEqual({
      name: '',
      style: 'list',
      show: true,
    });
    // Not a number: the server names the field.
    expect(
      settingsFrom(fields, { name: 'x', count: 'viele', style: 'list', show: true }).count,
    ).toBe('viele');
  });
});
