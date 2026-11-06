package de.mwmrs.nexura.plugins.comments;

/** Outcome of a submission, shown once on the next page view of the author. */
enum Notice {
    PENDING("success", "Danke! Dein Kommentar erscheint, sobald er freigegeben ist."),
    PUBLISHED("success", "Danke! Dein Kommentar ist veröffentlicht."),
    TOO_FAST("error", "Das ging sehr schnell. Bitte prüfe deinen Kommentar und sende ihn noch einmal."),
    FORM_EXPIRED("error", "Das Formular ist abgelaufen. Bitte sende deinen Kommentar noch einmal."),
    RATE_LIMITED("error", "Du hast in kurzer Zeit viele Kommentare geschrieben. Bitte versuche es später noch einmal."),
    EMPTY("error", "Bitte schreibe einen Kommentar."),
    TOO_LONG("error", "Dein Kommentar ist zu lang."),
    TOO_MANY_LINKS("error", "Dein Kommentar enthält zu viele Links."),
    TOO_DEEP("error", "Auf diesen Kommentar kann nicht mehr geantwortet werden."),
    CLOSED("error", "Die Kommentare sind geschlossen.");

    private final String kind;
    private final String message;

    Notice(String kind, String message) {
        this.kind = kind;
        this.message = message;
    }

    boolean success() {
        return kind.equals("success");
    }

    NoticeView view() {
        return new NoticeView(kind, message);
    }
}
