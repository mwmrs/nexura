/**
 * Write path of the importer (SPEC §16): creates and updates users, terms, media, content, menus,
 * redirects and settings without a session and remembers imported records in {@code import_mapping}, so that
 * a second run updates instead of duplicating. Knows nothing about WordPress; reading and converting the
 * source is the importer module's job. Only the importer uses this package.
 */
package de.mwmrs.nexura.core.importing;
