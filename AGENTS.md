# Instructions for coding agents

These rules apply to every agent and every person working on this repository
(Claude Code, Codex, Copilot, Cursor and others). They are not optional.

## Releasing a new version (mandatory)

Before starting any release (pushing a `vX.Y.Z` tag or running the
"Build & Publish Release" workflow), you MUST:

1. **Write `notes.md` for that exact version.** The first line must be
   `## What's new in vX.Y.Z`, using the exact version being released
   (for example `## What's new in v1.1.11`). Then list the user-facing changes.
2. **Commit `notes.md` to `main` before the release starts.** The workflow reads
   the file from the commit it builds.
3. **Save it as UTF-8 without a byte order mark**, with plain `\n` line endings.
   In Windows PowerShell use `Set-Content -Encoding utf8NoBOM` (PowerShell 7), or
   `[IO.File]::WriteAllText("notes.md", $text)`. Do not use `-Encoding utf8` in
   Windows PowerShell 5, which adds a byte order mark.
4. **Do not use em dashes or en dashes** in release notes, the README or the website.

The release workflow enforces rule 1. A stable release fails before building
if `notes.md` is missing or does not name `vX.Y.Z` as a whole word, so `v1.1.1`
does not match `v1.1.10`. Never weaken, skip or work around this check to get a
release out: fix `notes.md` instead. Pre-releases (versions with a `-`, such as
`1.2.0-beta.1`) may skip notes.

## After a release

- Point the download links in `README.md` and `docs/index.html` at the new version,
  and update the "New in" list on the website.
- Check that all four files exist on the release: the `arm64-v8a`, `armeabi-v7a`
  and `universal` APKs, and `SHA256SUMS.txt`.

## Checks before pushing

CI runs `gradle assembleDebug` and `gradle :app:testDebugUnitTest`. Keep both green.
