// Texts of the liveblog page (SPEC §12). The plugin brings its own German texts; the server checks
// every action again.

export const TEXT = {
  title: 'Liveblog',
  intro:
    'Einträge zu Beiträgen mit dem Format „Liveblog“ posten. Neue Einträge erscheinen sofort im Beitrag, neueste oben.',
  none: 'Keine Liveblogs. Setze im Editor das Format eines Beitrags auf „Liveblog“.',
  entries: (count: number) =>
    count === 0 ? 'noch keine Einträge' : count === 1 ? '1 Eintrag' : `${count} Einträge`,
  closed: 'Beendet',
  back: 'Alle Liveblogs',
  view: 'Beitrag ansehen',
  edit: 'Im Editor öffnen',
  notLive: 'Der Beitrag ist noch nicht veröffentlicht: Leser sehen die Einträge erst danach.',
  newEntry: 'Neuer Eintrag',
  placeholder: 'Was gibt es Neues? Leerzeile = neuer Absatz, Links werden erkannt.',
  entryTitle: 'Überschrift (optional)',
  label: 'Label',
  noLabel: 'Kein Label',
  highlightNeedsTitle:
    'Mit diesem Label steht der Eintrag in „Das Wichtigste in Kürze“. Eine Überschrift liest sich dort besser als der Textanfang.',
  markup: '**fett**, *kursiv*, [Linktext](https://…), Zeilen mit „- “ werden eine Liste.',
  send: 'Senden',
  sending: 'Wird gesendet …',
  shortcut: 'Strg+Enter sendet.',
  length: (used: number, max: number) => `${used} / ${max}`,
  tooLong: (max: number) => `Höchstens ${max} Zeichen.`,
  posted: 'Eintrag gepostet.',
  saved: 'Eintrag geändert.',
  deleted: 'Eintrag gelöscht.',
  closedHint: 'Der Liveblog ist beendet und nimmt keine neuen Einträge an.',
  recent: 'Letzte Einträge',
  noEntries: 'Noch keine Einträge.',
  edited: 'bearbeitet',
  editEntry: 'Bearbeiten',
  save: 'Speichern',
  cancel: 'Abbrechen',
  deleteEntry: 'Löschen',
  deleteConfirm: 'Eintrag löschen?',
  deleteHint: 'Der Eintrag verschwindet aus dem Beitrag. Das lässt sich nicht rückgängig machen.',
  close: 'Liveblog beenden',
  closeConfirm: 'Liveblog beenden?',
  closeHint:
    'Der Beitrag zeigt „Beendet“, neue Einträge sind nicht mehr möglich. Du kannst ihn später wieder öffnen.',
  reopen: 'Wieder öffnen',
  closedDone: 'Liveblog beendet.',
  reopenedDone: 'Liveblog wieder geöffnet.',
  failed: {
    403: 'Dafür fehlt dir die Berechtigung.',
    404: 'Den Liveblog oder Eintrag gibt es nicht mehr, oder du darfst ihn nicht bearbeiten.',
    409: 'Der Liveblog ist beendet und nimmt keine neuen Einträge an.',
    422: 'Der Text ist leer oder zu lang, die Überschrift zu lang oder das Label nicht mehr vorgesehen.',
  } as Record<number, string>,
  failedOther: 'Das hat nicht geklappt. Bitte noch einmal versuchen.',
  tileTitle: 'Liveblog',
  tileOpen: (count: number) =>
    count === 0
      ? 'Kein offener Liveblog.'
      : count === 1
        ? 'Ein offener Liveblog.'
        : `${count} offene Liveblogs.`,
  tileLink: 'Posten',
};

/** The message for a failed action, by HTTP status. */
export function failure(status: number): string {
  return TEXT.failed[status] ?? TEXT.failedOther;
}

/** Length in characters as the server counts them (code points). */
export function length(text: string): number {
  return [...text.trim()].length;
}

/** An entry for the API: title and label only when given (the server clears omitted ones). */
export function entryInput(
  body: string,
  title: string,
  label: string,
): { body: string; title?: string; label?: string } {
  const input: { body: string; title?: string; label?: string } = { body };
  if (title.trim()) input.title = title.trim();
  if (label) input.label = label;
  return input;
}
