import type { Route } from './lib/router.svelte';

export const routes: Route[] = [{ path: '/', load: () => import('./routes/Overview.svelte') }];
