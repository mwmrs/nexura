import { PLUGIN_PAGE_ROUTE } from './lib/nav';
import type { Route } from './lib/router.svelte';

const contents = () => import('./routes/ContentList.svelte');
const terms = () => import('./routes/TermList.svelte');
const editor = () => import('./routes/ContentEditor.svelte');

export const routes: Route[] = [
  { path: '/', load: () => import('./routes/Overview.svelte') },
  { path: '/posts', load: contents, props: { type: 'post' } },
  // "new" before ":id", which would take it otherwise.
  { path: '/posts/new', load: editor, props: { type: 'post' } },
  { path: '/posts/:id', load: editor, props: { type: 'post' } },
  { path: '/pages', load: contents, props: { type: 'page' } },
  { path: '/pages/new', load: editor, props: { type: 'page' } },
  { path: '/pages/:id', load: editor, props: { type: 'page' } },
  { path: '/categories', load: terms, props: { taxonomy: 'category' } },
  { path: '/tags', load: terms, props: { taxonomy: 'tag' } },
  { path: '/media', load: () => import('./routes/MediaLibrary.svelte') },
  { path: '/media/ai', load: () => import('./routes/AltTextRun.svelte') },
  { path: '/menus', load: () => import('./routes/MenuList.svelte') },
  { path: '/menus/:id', load: () => import('./routes/MenuDetail.svelte') },
  { path: '/redirects', load: () => import('./routes/RedirectList.svelte') },
  { path: '/users', load: () => import('./routes/UserList.svelte') },
  { path: '/users/:id', load: () => import('./routes/UserDetail.svelte') },
  { path: '/groups', load: () => import('./routes/GroupList.svelte') },
  { path: '/groups/:id', load: () => import('./routes/GroupDetail.svelte') },
  { path: '/themes', load: () => import('./routes/ThemeList.svelte') },
  { path: '/plugins', load: () => import('./routes/PluginList.svelte') },
  { path: '/profile', load: () => import('./routes/Profile.svelte') },
  // Admin pages of plugins; "/plugin", so that the entry "Plugins" does not count as active.
  { path: PLUGIN_PAGE_ROUTE, load: () => import('./routes/PluginPage.svelte') },
];
