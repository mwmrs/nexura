import type { Component } from 'svelte';

type Loader = () => Promise<{ default: Component<any> }>;

/** Admin pages and tiles of the built-in plugins: plugins/<id>/admin/<Component>.svelte. */
const MODULES = import.meta.glob<{ default: Component<any> }>(
  '../../../../plugins/*/admin/*.svelte',
);

const LOADERS = new Map<string, Loader>(
  Object.entries(MODULES).map(([path, load]) => {
    const [, plugin, component] = /plugins\/([^/]+)\/admin\/([^/]+)\.svelte$/.exec(path)!;
    return [`${plugin}/${component}`, load];
  }),
);

export function pluginComponent(plugin: string, component: string): Loader | undefined {
  return LOADERS.get(`${plugin}/${component}`);
}
