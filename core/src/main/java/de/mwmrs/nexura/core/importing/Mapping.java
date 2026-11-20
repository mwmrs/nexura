package de.mwmrs.nexura.core.importing;

/**
 * Where an imported record ended up.
 *
 * @param targetId ID of the Nexura record
 * @param linked        true if the record existed before the import and is never changed by it
 * @param targetVersion version of the target after the import, null if not tracked
 */
public record Mapping(long targetId, boolean linked, Long targetVersion) {
}
