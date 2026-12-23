# Contributing to Polars

Thank you for taking the time to improve Polars.

Polars is an Android fork of xnotes focused on scientific, mathematical, and physics note-taking: handwriting, PDFs, equations, data analysis, OCR, and research workflows. All contribution requirements below follow the same rules as xnotes.

The rules below apply to every pull request. A poorly prepared pull request can take longer to review than the change would take to write from scratch, so pull requests that do not follow these rules may be closed without review.

## Summary

- **Focused, tested contributions:** use small pull requests you understand and can explain; unreviewed AI output is not accepted, and every PR must name the device model, Android version, and stylus used for testing.
- **AI and review disclosure:** every PR description must include an **AI usage** section naming models and environments, or state that none were used. Review is not guaranteed, and the maintainer may push, squash, or reimplement changes.
- **Commit style:** plain imperative titles without type prefixes or trailing periods, wrapped bodies explaining what was wrong and why the change fixes it, and no AI attribution trailers; credit is recorded in commit history.
- **Screenshots and recordings:** expected wherever they make a UI or behaviour change easier to review, with before/after recordings for changes that alter behaviour.
- **License and REUSE:** contributions are MIT-licensed; keep `REUSE.toml` annotations, `LICENSES/`, the in-app license list, and `reuse lint` in sync.
- **Vault and sync safety:** preserve format-2 opaque encrypted folders/names, AAD version binding, legacy format-1 readability, and add or update `VaultCryptoTest` and `SyncPathsTest` for cryptographic or sync changes.

## AI-generated code

AI tools may be used to write code. Unreviewed AI output is not accepted.

- The contributor must understand every line of the pull request and be able to explain any of it on request.
- A small number of well-understood pull requests is far more useful than many unreviewed ones, each of which the maintainer would have to review alone.
- Every pull request description must include an **AI usage** section naming the models and the environment used (for example, "Claude Opus 5.5 in Claude Code" or "Gemini in Cursor"), or stating that none were used.

## Testing

Every pull request must state the device model, Android version and stylus the change was tested on.

## Screenshots and recordings

Screenshots and screen recordings are not mandatory, but they are expected wherever they make a change easier to review:

- A screenshot, wherever one shows the change faster than a description.
- A screen recording, wherever motion or interaction matters.
- Before and after recordings, wherever the change alters existing behaviour.

## Bug fixes and UI changes

Bug fixes are always welcome.

The maintainer is particular about the app's design. Pull requests that significantly change the UI are welcome, but they are merged only if the maintainer is satisfied with the design, and they may remain unreviewed for a long time.

## Commits

Commit messages follow the style of the existing history:

- The title is a plain imperative sentence, with no type prefix such as `feat(toolbar):` and no trailing period.
- Lines are wrapped at 72 columns.
- The body explains what was wrong and why the change fixes it.
- AI attribution goes in the pull request description only. Commits must not carry trailers such as `Generated with ...` or an AI `Co-Authored-By`.

For example:

```
Reopen the wet pad layer after a rotation

The pad's buffer is turned to the display once, when its layer and
surface are made. After a rotation it stayed turned the old way, so
panels that cannot turn a layer themselves copied it every refresh
and the ink lagged or waited for pen up.
```

## Review and credit

Review is not guaranteed. Any pull request may remain unreviewed or be closed without detailed feedback; this is not a judgement of the effort put into it.

The maintainer may push changes to a pull request, squash it, or reimplement the change and close the pull request. Credit is recorded in the commit history only:

- If most of the contributed code is kept, its commits keep the contributor as the author.
- If the change is rewritten, the contributor is credited with a `Co-authored-by` trailer on the commit.

## License

By submitting a pull request, you agree that your contribution is licensed under the [MIT License](LICENSE).

Polars also follows the [REUSE](https://reuse.software/) specification so every bundled file has clear licensing information:

- The canonical license texts live in `LICENSES/`.
- `REUSE.toml` maps project and third-party paths to their copyright notices and SPDX license identifiers. Project-authored files default to MIT; vendored code, fonts, native libraries and bundled data have their own annotations.
- When you add a third-party file, add its license text to `LICENSES/` and add or update the matching `[[annotations]]` entry in `REUSE.toml` (or put `SPDX-FileCopyrightText` and `SPDX-License-Identifier` comments in the file itself). Update the in-app license list in `app/src/main/java/com/xnotes/ui/OpenSourceLicensesPane.kt` when a bundled component changes.
- Run `reuse lint` before opening a pull request. The GitHub workflow runs the same check.

## Thank you to the open-source community

Polars exists because of the open-source community around the xnotes environment. We are grateful to everyone who has contributed code, ports, bug reports, translations, documentation, testing, and ideas to this ecosystem.

Special thanks to:

- [NeDDy3z / Sponka](https://github.com/NeDDy3z/Sponka)
- [shardulvs / xnotes-android](https://github.com/shardulvs/xnotes-android/)
- [wesleydanieell / xnotes-android](https://github.com/wesleydanieell/xnotes-android)
- [DarkL0gos / xnotes-linux](https://github.com/DarkL0gos/xnotes-linux)
- [Cryptomator](https://github.com/cryptomator/cryptomator) — open design inspiration for encrypted folders whose contents and file/folder names are obscured. Polars does not bundle Cryptomator code (Cryptomator is GPL-3.0-only); the design is implemented independently under Polars' MIT-licensed code and credited in the in-app license browser and privacy documentation. Polars' vault format is its own and is not byte-compatible with Cryptomator vaults.

Your work made this project possible.

## Encrypted folders and synchronization contributions

If you change vault encryption, physical-name handling, or sync integration, keep format-2 encrypted folders opaque end to end:

- Never place plaintext note contents or logical file/folder names in an encrypted folder's SAF tree, sync records, logs, Trash metadata, caches, or sidecars. The only plaintext marker at the vault root is `.xnotes-vault`.
- Keep the `.xnotes-vault` marker and all `xf.*`/`xd.*` encrypted entries syncable as opaque files/folders through Google Drive sync, companion grants, and ordinary folder-sync tools; conflict-copy names must remain suffix-safe and decryptable.
- Preserve header-version AAD binding so a format-2 vault cannot be downgraded to legacy format-1 handling, and keep legacy format-1 vaults readable without silently weakening new vaults.
- Add or update unit tests in `VaultCryptoTest` and `SyncPathsTest` when changing the name format, key derivation, sync kinds, or conflict naming, and run `reuse lint` plus the JVM tests before opening a pull request.
