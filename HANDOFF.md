# HANDOFF — casehub-neocortex

## Last Session

Implemented and landed #1401 (BiomlSchemaValidator — D17 schema enforcement). Started #1402 (BioML duplicate detection) — mechanical pre-filter complete, LLM merge reviewer not started.

### #1401 — BiomlSchemaValidator (landed)

Line-by-line state machine between LLM output and BiomlParser. Strips unknown metadata keys per block type, records deviations to a catalog. FixScript interface with rename/drop factories runs before validation. 27 tests, all green. Landed as `e259cf69b`.

### #1402 — BiomlDuplicateDetector (in progress)

Mechanical pre-filter for overlapping scope dedup. Four detection methods: event candidates (date overlap + participant intersection + id similarity), entity candidates (canonical/alias name matching), cognitive candidates (same kind + content similarity), theme candidates (same kind + id/description similarity). Uses Jaccard word similarity. 23 tests, all green.

**Remaining:** LlmMergeReviewer (shows two candidate blocks side-by-side, gets merge/keep decision from LLM), merge logic (combine unique content, write supersession anchors per D11), targeted fix dedup (D16 integration).

## Publish blockers

- **neocortex canonical**: rebase conflict in `docs/blog/INDEX.md` — remote main diverged. 29 unpublished commits.
- **work canonical**: rebase already in progress. 18 unpublished commits.

Both need manual resolution before publishing.

## Immediate Next Step

Continue #1402 — implement LlmMergeReviewer interface and merge logic with supersession anchor writing.

## References

- `docs/specs/issue-1391-bioml/2026-12-15-bioml-design.md` — BioML format spec
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/` — all BioML source
- `docs/blog/2026-12-17-mdp03-strip-what-you-dont-know.md` — diary entry for #1401
