package de.mwmrs.nexura.core.admin;

import java.util.List;

/** The fields of a group; an update replaces them, including all members. */
public record GroupInput(String name, String description, List<Long> memberIds) {
}
