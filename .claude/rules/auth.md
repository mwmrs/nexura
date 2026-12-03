---
paths:
  - "**/auth/**"
  - "**/*Account*"
  - "**/*Login*"
  - "**/*Session*"
  - "**/*EmailChange*"
  - "**/partials/auth-*"
  - "app/src/test/**/testing/**"
---

# Authentication and accounts

Moved from the root CLAUDE.md (loads only when working on matching files).

- **Authentication.** Server-side sessions (`core.auth.SessionService`, table `session`, only SHA-256 of the token) via the cookie `__Host-nexura-session`; `app.auth.SessionAuthenticationMechanism` authenticates site and `/api` alike. Only `SessionState.COMPLETE` sessions get a security identity (role = lower-case `Role`); sessions waiting for the second factor, 2FA setup or a password change are anonymous with a `CurrentSession` attribute and can reach only their step (`PendingStepFilter`, challenge). The current session is `identity.getAttribute(CurrentSession.ATTRIBUTE)`. Every state-changing form posts a `csrf` field (`CsrfTokens`: bound to the session, or before login to the `__Host-nexura-pre` cookie) and passes `OriginFilter`. Sensitive actions call `AuthService.requireFreshReauth`. Security-relevant events go to `SecurityEvents` (own transaction). Client IPs come only from `app.web.ClientAddress` and are stored only through `IpHasher`. Password hashing runs outside DB transactions. Mail links are built from `nexura.site.base-url`, never from the request.
- **API tokens** (SPEC §13.6, #99). `core.auth.ApiTokens` (table `api_token`, only SHA-256, prefix `nx_`) and `app.auth.ApiTokenAuthenticationMechanism`/`ApiTokenIdentityProvider`: `Authorization: Bearer` only on `/api/v1/*`, priority below the session cookie, an unusable token fails with 401. The identity has the user's role but **no `CurrentSession`**, so `ApiCsrfFilter` skips it and `Caller.session()` answers 401; only active `author`/`contributor` accounts (checked on every request). Admins issue and revoke them through `UserManager` (fresh re-auth); revoking sessions, changing the role and deactivating revoke all of a user's tokens. New ways to end a user's access must revoke tokens too.
- **E-mail change.** `core.auth.EmailChangeService`: `POST /account/email` (fresh re-auth) issues an `email_change` token that carries the address in `one_time_token.new_email` and mails it to the new address; addresses of other accounts get the same answer but no mail. `/account/email/{token}` and `/account/email/confirm` are method-level `@PermitAll` inside the class-level `@Authenticated` `AccountResource`, because the link arrives from a webmail without the strict session cookie; the GET only moves the token into the cookie, the POST changes the address (mail scanners open links). Lock the user row before touching their tokens, as `UserManager` does.
- **Account pages.** `login`, `account` and `password-reset` are theme templates with built-in fallbacks in `core/src/main/resources/nexura/defaults/templates/`; the forms are the overridable partials `partials/auth-*.html` and get an `AuthView` as `auth`. Resources under `app.site` (`LoginResource`, `AccountResource`, …) only route; logic is in `core.auth`.
- **Auth tests.** Use `app.testing.Browser` (cookies, CSRF token, own client IP per instance via `X-Forwarded-For`) and `Accounts` (users with password/TOTP, codes, session ageing). Seed users have the password `nexura-dev-passwort`; `@TestSecurity` still works for tests that do not need a real session.
