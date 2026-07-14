# Releasing

Securai publishes `securai-core` and `securai-ktor` to Maven Central via the
[Central Portal](https://central.sonatype.com), signed and automated from a tagged GitHub
release. This document is the checklist.

> ⛔ **Release gate — model license.** The current embedded model is a *development
> bootstrap*: it is derived from a Kaggle dataset whose license is "Unknown", so
> redistributing the weights is not yet permitted. **Do not publish a release until this is
> resolved** — retrain on a clearly licensed corpus, or obtain explicit permission. See
> [`model/MODEL_CARD.md`](model/MODEL_CARD.md).

## One-time setup

1. **Central Portal account + namespace.** Register at central.sonatype.com and verify the
   `io.github.yunusemrehalil` namespace (GitHub-repo proof). Generate a **user token** and
   store it securely outside the repository.
2. **GPG signing key.** Generate a key, publish the public key to a keyserver, and export
   the ASCII-armored *secret* key for CI. Keep the private key and `*.gpg` files out of git.
3. **GitHub Actions secrets.** In the repo settings (Settings → Secrets and variables →
   Actions), add these — the [release workflow](.github/workflows/publish.yml) maps them to
   the Gradle properties the publish plugin reads. Set them from your token / key; never
   paste secret values into the repo or a build file:

   | GitHub secret | Value |
   |---|---|
   | `MAVEN_CENTRAL_USERNAME` | Central Portal token username |
   | `MAVEN_CENTRAL_PASSWORD` | Central Portal token password |
   | `SIGNING_KEY_ID` | GPG key id (last 8 chars of the key fingerprint) |
   | `SIGNING_PASSWORD` | GPG key passphrase |
   | `GPG_KEY_CONTENTS` | ASCII-armored GPG *secret* key |

4. **GitHub Pages** (for the API docs deploy): Settings → Pages → Source = "GitHub Actions".

## Verify locally (no credentials needed)

```sh
./gradlew publishToMavenLocal
```

This assembles and publishes the full artifact set — main jar, `-sources.jar`,
`-javadoc.jar`, `.pom`, and Gradle `.module` metadata — to `~/.m2` for both modules, so you
can confirm the coordinates and POM before a real release. Signing is exercised only on the
real publish (it needs the CI key).

## Cut a release

1. Update [`CHANGELOG.md`](CHANGELOG.md): move `## [Unreleased]` items under a new
   `## [X.Y.Z]` heading.
2. Create a GitHub **release** with tag `vX.Y.Z` (the workflow strips the leading `v`;
   Central rejects `-SNAPSHOT`).
3. The [`Publish`](.github/workflows/publish.yml) workflow runs
   `publishToMavenCentral -PsecuraiVersion=X.Y.Z` — signed, sent to the Central Portal, and
   auto-released. The [`Docs`](.github/workflows/docs.yml) workflow deploys the Dokka site.
4. Publish `1.0.0-alpha01` first and validate it in a real application before releasing
   `1.0.0`.

Correct POM `url`/`scm` also gets the libraries auto-listed on [klibs.io](https://klibs.io).
