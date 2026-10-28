/** German UI texts (SPEC §15). Further languages get a dictionary with the same keys. */
export const de = {
  'app.title': 'Nexura',
  'app.loading': 'Wird geladen …',
  'app.error': 'Die Verwaltung konnte nicht geladen werden. Bitte die Seite neu laden.',
  'nav.label': 'Hauptnavigation',
  'nav.overview': 'Übersicht',
  'nav.website': 'Zur Website',
  'session.logout': 'Abmelden',
  'session.logoutFailed':
    'Abmelden ist fehlgeschlagen. Bitte die Seite neu laden und erneut versuchen.',
  'noAccess.title': 'Kein Zugang',
  'noAccess.text':
    'Die Verwaltung steht nur Mitwirkenden, Autoren, Redakteuren und Administratoren offen.',
  'notFound.title': 'Seite nicht gefunden',
  'overview.title': 'Übersicht',
  'overview.welcome': 'Willkommen, {name}.',
} as const;

export type MessageKey = keyof typeof de;
