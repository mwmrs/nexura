import type { Route } from './lib/router.svelte';

const contents = () => import('./routes/ContentList.svelte');
const terms = () => import('./routes/TermList.svelte');

export const routes: Route[] = [
  { path: '/', load: () => import('./routes/Overview.svelte') },
  { path: '/posts', load: contents, props: { type: 'post' } },
  { path: '/pages', load: contents, props: { type: 'page' } },
  { path: '/categories', load: terms, props: { taxonomy: 'category' } },
  { path: '/tags', load: terms, props: { taxonomy: 'tag' } },
  { path: '/users', load: () => import('./routes/UserList.svelte') },
  { path: '/users/:id', load: () => import('./routes/UserDetail.svelte') },
  { path: '/groups', load: () => import('./routes/GroupList.svelte') },
  { path: '/groups/:id', load: () => import('./routes/GroupDetail.svelte') },
];
