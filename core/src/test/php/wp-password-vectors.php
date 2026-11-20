<?php
// Test vectors for LegacyPasswords (SPEC §13.5), computed with WordPress' own code.
// Usage (prints Java test rows; passwords are invented, never real accounts):
//   core/src/test/php/wp-password-vectors.sh <path to wp-includes>
// The hashing lines follow wp_hash_password() in wp-includes/pluggable.php; phpass is
// the original class-phpass.php from the given installation.
require $argv[1] . '/class-phpass.php';

function wp_prefixed(string $password, int $cost): string {
    $pre = base64_encode(hash_hmac('sha384', trim($password), 'wp-sha384', true));
    return '$wp' . password_hash($pre, PASSWORD_BCRYPT, ['cost' => $cost]);
}

function portable(string $password, string $id): string {
    $hash = (new PasswordHash(8, true))->HashPassword($password);
    return $id . substr($hash, 3);
}

function row(string $kind, string $password, string $hash): void {
    // Re-check with WordPress' own logic (wp_check_password without filters).
    if ($kind === 'wp') {
        $ok = password_verify(base64_encode(hash_hmac('sha384', $password, 'wp-sha384', true)), substr($hash, 3));
    } elseif ($kind === 'phpass') {
        $ok = (new PasswordHash(8, true))->CheckPassword($password, $hash);
    } elseif ($kind === 'md5') {
        $ok = hash_equals($hash, md5($password));
    } else {
        $ok = password_verify($password, $hash);
    }
    printf("            Arguments.of(\"%s\", \"%s\", \"%s\", %s),\n", $kind,
        addcslashes($password, "\"\\"), $hash, $ok ? 'true' : 'false');
}

$long = rtrim(str_repeat('Lange Passphrase ohne Ende ', 4)); // > 72 bytes
foreach (['korrekt Pferd Batterie', 'Grüße aus Köln ß€', $long] as $p) {
    row('wp', $p, wp_prefixed($p, 5));
    row('phpass', $p, (new PasswordHash(8, true))->HashPassword($p));
    row('bcrypt', $p, password_hash($p, PASSWORD_BCRYPT, ['cost' => 5]));
}
// phpBB variant: crypt_private() treats $H$ like $P$, so the $P$ result with another id
// cannot be used; compute it with the same routine through a subclass.
class Phpbb extends PasswordHash {
    function hashH(string $p): string {
        return $this->crypt_private($p, '$H$' . $this->itoa64[8] . $this->encode64($this->get_random_bytes(6), 6));
    }
}
row('phpass', 'phpBB-Benutzer', (new Phpbb(8, true))->hashH('phpBB-Benutzer'));
row('md5', 'altes Passwort', md5('altes Passwort'));
// WordPress trims when hashing but not when checking: " leer " only matches as "leer".
$trimmed = wp_prefixed(' leer ', 5);
row('wp', ' leer ', $trimmed);
row('wp', 'leer', $trimmed);
