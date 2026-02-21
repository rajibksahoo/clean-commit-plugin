# Clean Commit — IntelliJ Plugin

Git workflow assistant that automates **fetch → rebase → squash → force-push** with `--force-with-lease` in one click. Keeps your feature branches clean before merge.

## Requirements

- IntelliJ IDEA 2025.1 — 2025.3.x (Community or Ultimate)
- Git integration enabled (bundled Git4Idea plugin)

## Installation

### From Source

```bash
git clone <repo-url>
cd clean-commit-plugin
./gradlew buildPlugin
```

The plugin zip is generated at `build/distributions/clean-commit-plugin-*.zip`.

Install via **Settings → Plugins → ⚙ → Install Plugin from Disk…** and select the zip.

### Development

```bash
./gradlew runIde
```

Opens a sandboxed IntelliJ instance with the plugin loaded.

## Usage

1. Open a Git project in IntelliJ IDEA.
2. Open the **Clean Commit** tool window from the right sidebar (or press `Ctrl+Shift+K`).
3. The panel displays your current branch, hygiene stats (commits behind, modified files, untracked files), and available target branches.
4. Select a target branch (develop, master, main, or pick from "Other").
5. Configure options:
   - **Squash commits** — Combine all commits on your branch into one before pushing.
   - **Include uncommitted** — Commit staged changes before the workflow runs. You'll be prompted for a commit message.
   - **Include unstaged** — Stage all files (`git add -A`) before committing.
6. Review the command preview to see exactly what will run.
7. Click **Run Clean Commit**. A confirmation dialog appears before force-pushing.

## What It Does

The workflow executes these steps in sequence:

| Step | Command | When |
|------|---------|------|
| Stage all | `git add -A` | If "include unstaged" is on |
| Commit | `git commit -m "<message>"` | If "include uncommitted" is on |
| Fetch | `git fetch origin` | Always |
| Rebase | `git rebase origin/<target>` | Always |
| Squash | `git rebase -i $(git merge-base HEAD origin/<target>)` | If "squash" is on |
| Push | `git push --force-with-lease origin <branch>` | Always |

## Safety Model

### Protected Branches

Configure protected branches in **Settings → Tools → Clean Commit → Safety**. The plugin refuses to force-push to any branch on this list. Defaults: `main`, `master`, `develop`.

### Force-Push Confirmation

A confirmation dialog always appears before force-pushing, showing:
- The branch that will be force-pushed
- That `--force-with-lease` is used (prevents overwriting others' work)

This can be configured in settings.

### Backup Refs

Before every force-push, the plugin creates a backup ref at:

```
refs/backup/<branch-name>/<timestamp>
```

If something goes wrong, restore your previous state:

```bash
# List backup refs
git for-each-ref refs/backup/

# Restore from a backup
git reset --hard refs/backup/feature-login/2025-06-15T14-30-00
```

Backup refs can be disabled in settings.

### Lease Protection

`--force-with-lease` ensures the push only succeeds if no one else has pushed to the branch since your last fetch. If the remote has new commits, the push is rejected and you're notified.

## Settings

Located at **Settings → Tools → Clean Commit**:

| Setting | Default | Description |
|---------|---------|-------------|
| Default target branch | `develop` | Pre-selected target branch |
| Always squash | `true` | Squash toggle default state |
| Include uncommitted by default | `true` | Include uncommitted toggle default |
| Protected branches | `main, master, develop` | Branches that cannot be force-pushed |
| Confirm before force push | `true` | Show confirmation dialog |
| Create backup ref | `true` | Save ref before force-push |
| Show command preview | `true` | Display command preview panel |

## Conflict Handling

If a rebase conflict occurs, the workflow stops and a notification appears with options to:
- Open the merge tool to resolve conflicts
- Abort the rebase to return to the previous state

After resolving conflicts manually, re-run the workflow.

## Building & Testing

```bash
# Compile
./gradlew compileKotlin

# Run tests
./gradlew test

# Build plugin distribution
./gradlew buildPlugin

# Verify plugin descriptor
./gradlew verifyPlugin

# Run in sandbox IDE
./gradlew runIde
```

## License

MIT
