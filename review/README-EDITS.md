# README Edits Applied — 2026-11-29

**File changed:** `src/main/java/com/openclaw/bot/sentiment/README.md`

## Changes

1. **§8 (new) — Known Bugs**
   - Critical: BUG-1 (model reload per batch headline), BUG-2 (mismatched model label).
   - High: BUG-3 (hardcoded paths), BUG-4 (unbounded memory), BUG-5 (inconsistent disagreement escalation).
   - Medium: BUG-6 (no graceful shutdown).
2. **§9 (new) — Improvement Backlog**
   - P0: IMP-1…IMP-3 · P1: IMP-4…IMP-6 · P2: IMP-7…IMP-9 · P3: IMP-10…IMP-12.
3. **§10 (renumbered from §8) — Known Pitfalls & Conventions**
   - Added cross-references to BUG-1 and BUG-5.
   - Added pointer to `EARS-SPEC.md`.

## What was NOT changed

- The package's flat `README.md` architecture diagrams, CLI flags table, and JSON schema (§1–§7) remain accurate and were left untouched.
- No Java source was modified — this was a review-only pass.

## Note on the planning docs

`addon.md`, `notes.md`, and `newfile.md` describe features (`--concurrency`, `--max-deep-per-batch`, `--file` Finnhub JSON auto-detection) that are **not implemented** in the code. The README's §9 IMP-11 records this gap. Do not document these as available flags.
