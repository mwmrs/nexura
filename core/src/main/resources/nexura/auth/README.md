# common-passwords.txt

Blocklist for the password policy (SPEC §13.1, NIST SP 800-63B). Passwords on
this list are rejected, compared case-insensitively.

Source: [SecLists](https://github.com/danielmiessler/SecLists) at commit
`fd02038d8b47e2f9d28d75ab3719f5ecf7f2d571`, MIT license (`common-passwords.LICENSE`):

- `Passwords/Common-Credentials/xato-net-10-million-passwords-1000000.txt`
- `Passwords/Common-Credentials/100k-most-used-passwords-NCSC.txt`

Processing: NFC, lower case, only entries with 12 to 128 characters (shorter
passwords are rejected by the length rule anyway), deduplicated, sorted.
