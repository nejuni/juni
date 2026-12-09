# Feature change checklist

Before coding, identify the feature's entry point, state owner, persistence, platform bridge, runtime service, dependencies, manifest contributions, workflow secrets, and tests. Search names and call sites across `app`, `shared`, `sharedUi`, `native`, `.github`, README, and docs.

## Adding a feature

- Keep Android framework access in `app`; shared UI should use a narrow host/interface boundary.
- Put blocking scans, database work, and image decoding off the main/audio thread.
- Define settings defaults, serialization, migration, reset behavior, and backup behavior.
- Add UI text/resources for supported locales and check accessibility labels/empty states.
- Add or update focused tests, and build affected variants.
- Document permission, network, storage, battery, and data retention effects.

## Removing a feature

Remove its visible routes/actions, state flows, host methods, jobs/services, persistence writers/readers, obsolete preference keys, dependencies, manifest permissions, CI secrets, tests that only cover removed behavior, and docs. Search both feature names and endpoints afterward. Retain shared parsers/models only when another supported feature still calls them. Verify what is present in the active ZIP baseline before assuming an earlier removal still applies.

## Offline boundary

This source requests `INTERNET` for optional Last.fm and online lyrics capabilities. A dependency alone does not prove runtime use, but inspect the active providers and settings before changing the permission. Update the privacy notes and visible feature controls together when network behavior changes.

For each substantive change, update `CODEBASE_GUIDE.md` and the relevant page in `docs/`. Keep this checklist current if the architecture or release process changes.
