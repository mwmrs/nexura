package de.mwmrs.nexura.core.importing;

import java.util.List;

/**
 * Result of importing one record.
 *
 * @param targetId ID of the Nexura record, null if skipped
 * @param notes    remarks for the import report, in German; never e-mail addresses or hashes
 */
public record Result(Outcome outcome, Long targetId, List<String> notes) {

    static Result of(Outcome outcome, Long targetId, List<String> notes) {
        return new Result(outcome, targetId, List.copyOf(notes));
    }
}
