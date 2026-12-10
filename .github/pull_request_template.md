## What and why

<!-- What changes, and the reason. Link the issue. -->

## How it was tested

<!-- Commands you ran (for example `make all`, `make all SERVICE=<service>`) and their results. -->

## Checklist

- [ ] Contracts untouched: nothing under `contracts/` changed. If a golden file had to change, the
      API change is intentional, the diff was read line by line, and the reason is in the commit message.
- [ ] Tests not weakened: no tests deleted, skipped or loosened, and no coverage gate
      (`jacoco.line.minimum`) or `checkstyle.xml` rule lowered.
- [ ] `MIGRATION_NOTES.md` updated with any behavior, dependency or config change.
- [ ] `make all` passes locally.
