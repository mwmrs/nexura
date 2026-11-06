// Texts and rules of the moderation page (SPEC §9). The plugin brings its own German texts; the
// server checks every action again.

export const STATUSES = ['pending', 'approved', 'spam', 'trash'] as const;
export type Status = (typeof STATUSES)[number];

/** What can be done with a comment of each status. Deleting is separate (admins, editors). */
export const ACTIONS: Record<Status, { to: Status; label: string }[]> = {
  pending: [
    { to: 'approved', label: 'Freigeben' },
    { to: 'spam', label: 'Spam' },
    { to: 'trash', label: 'Papierkorb' },
  ],
  approved: [
    { to: 'pending', label: 'Zurückziehen' },
    { to: 'spam', label: 'Spam' },
    { to: 'trash', label: 'Papierkorb' },
  ],
  spam: [
    { to: 'approved', label: 'Kein Spam, freigeben' },
    { to: 'trash', label: 'Papierkorb' },
  ],
  trash: [
    { to: 'pending', label: 'Wiederherstellen' },
    { to: 'approved', label: 'Freigeben' },
  ],
};

export const TEXT = {
  title: 'Kommentare',
  intro:
    'Kommentare freigeben, als Spam markieren oder in den Papierkorb legen. Autoren sehen die Kommentare zu ihren eigenen Beiträgen und Seiten.',
  statusNav: 'Status',
  status: {
    pending: 'Wartend',
    approved: 'Freigegeben',
    spam: 'Spam',
    trash: 'Papierkorb',
  } satisfies Record<Status, string>,
  empty: {
    pending: 'Keine Kommentare warten auf Freigabe.',
    approved: 'Keine freigegebenen Kommentare.',
    spam: 'Kein Spam.',
    trash: 'Der Papierkorb ist leer.',
  } satisfies Record<Status, string>,
  selectAll: 'Alle auswählen',
  select: (author: string) => `Kommentar von ${author} auswählen`,
  commentBy: (author: string) => `Kommentar von ${author}`,
  reply: 'Antwort',
  on: 'zu',
  deleteForever: 'Endgültig löschen',
  deleteConfirm: (count: number) =>
    count === 1 ? 'Kommentar endgültig löschen?' : `${count} Kommentare endgültig löschen?`,
  deleteHint:
    'Antworten auf diese Kommentare werden mitgelöscht. Das lässt sich nicht rückgängig machen.',
  done: (count: number) =>
    count === 1 ? 'Ein Kommentar geändert.' : `${count} Kommentare geändert.`,
  tileTitle: 'Kommentare',
  tileWaiting: (count: number) =>
    count === 0
      ? 'Keine Kommentare warten auf Freigabe.'
      : count === 1
        ? 'Ein Kommentar wartet auf Freigabe.'
        : `${count} Kommentare warten auf Freigabe.`,
  tileLink: 'Zur Moderation',
};
