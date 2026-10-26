import { Routes } from '@angular/router';

// Areas are added per milestone as lazy-loaded routes (SPEC §15).
export const routes: Routes = [{ path: '**', redirectTo: '' }];
