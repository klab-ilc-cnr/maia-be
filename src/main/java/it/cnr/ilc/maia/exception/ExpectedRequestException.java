package it.cnr.ilc.maia.exception;

/** A known application rejection, not a service outage or an unexpected bug. */
public final class ExpectedRequestException extends RuntimeException {

    public enum Reason {
        LEXO_DELETE_REFERENCED("lexo_delete_rejected", "Deletion not allowed: entity is referenced by existing annotations.",
                "Cancellazione non consentita: l'elemento è referenziato da annotazioni esistenti"),
        SEARCH_MODE_UNKNOWN("search_request_rejected", "searchMode unknown", "Modalità di ricerca non riconosciuta"),
        COOCCURRENCE_MODE_UNKNOWN("search_request_rejected", "searchMode unknown", "Modalità di co-occorrenza non riconosciuta"),
        COOCCURRENCE_MODE_MISSING("search_request_rejected", "co-occurrence mode missing", "Modalità di co-occorrenza mancante");

        private final String event;
        private final String legacyMessage;
        private final String logMessage;

        Reason(String event, String legacyMessage, String logMessage) {
            this.event = event;
            this.legacyMessage = legacyMessage;
            this.logMessage = logMessage;
        }

        public String event() {
            return event;
        }

        public String logMessage() {
            return logMessage;
        }
    }

    private final Reason reason;

    public ExpectedRequestException(Reason reason) {
        super(reason.legacyMessage);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
