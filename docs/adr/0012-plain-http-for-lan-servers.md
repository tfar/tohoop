# ADR-0012: Plain HTTP and private certificates for home servers

- **Status:** Proposed
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Would supersede:** ADR-0008 rule 3 (transport security)

## Context

ADR-0008 rule 3 allows plain `http://` for servers on a private network, and says the
Android network security config permits cleartext "only for this case".

Android cannot express that rule. The network security config allows cleartext per
domain name, not per IP range (`10.0.0.0/8`, `192.168.0.0/16`, `fc00::/7`), and it is fixed
at build time, so a user-entered host name cannot be added. On 2026-11-28 the maintainer
decided that M2 ships HTTPS only. The app refuses plain HTTP everywhere, and
`network_security_config.xml` sets `cleartextTrafficPermitted="false"`.

Home servers often have no public certificate. They use plain HTTP, or HTTPS with a
self-signed certificate or a private CA.

## Options

| # | Option | Pros | Cons |
|---|---|---|---|
| A | Keep HTTPS only with public CAs (current M2 state) | Strongest default. No new code. | Excludes home servers without a public certificate. |
| B | Trust user-installed CAs: `<certificates src="user" />` | Home servers with a private CA work over HTTPS. Certificate checks stay on. | Any CA the user installs (for example by a company profile) can read the traffic. |
| C | Allow cleartext in the platform config, enforce "private network only" in the HTTP client | Matches ADR-0008 wording. | The platform guard is off for the whole app. A bug in our check exposes app passwords on public networks. |
| D | Certificate pinning on first use (user confirms a fingerprint) | Works with self-signed certificates. No CA needed. | Own trust code. Certificate rotation needs a new confirmation. |

## Recommendation

Option **B**, with option A as the default for public hosts. B keeps encryption and
certificate validation. It needs a short help text that explains how to install the
home server's CA on the phone. Revisit C only if users need plain HTTP.

## Decision

Open. Do not build on this ADR until a human accepts it.

## Consequences

- If accepted, ADR-0008 rule 3 is superseded, and `network_security_config.xml` gets the
  `user` trust anchor.
- Desktop (Java engine) trusts the JVM trust store. Option B on desktop means the user adds
  the CA to the OS or JVM trust store; this needs its own help text.
