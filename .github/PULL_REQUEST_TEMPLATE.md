<!--
Thanks for contributing to Securai! Please keep PRs focused on one change.
See CONTRIBUTING.md for the full guidelines.
-->

## What & why

<!-- What does this change do, and why? Link any related issue: "Closes #123". -->

## Checklist

- [ ] Tests added or updated for behavior changes (parity fixtures unchanged unless the
      model was re-exported — see the fixture policy in CONTRIBUTING.md).
- [ ] `./gradlew ktlintCheck` and the relevant test tasks pass locally.
- [ ] Public API changes are intentional and `./gradlew apiDump` was run (dumps committed).
- [ ] KDoc added for any new `public` declaration.
- [ ] `CHANGELOG.md` updated under `## [Unreleased]` for user-visible changes.
- [ ] `model/` files were **not** hand-edited (regenerated via the notebook if the model changed).

## Notes for reviewers

<!-- Anything worth calling out: trade-offs, follow-ups, areas needing a closer look. -->
