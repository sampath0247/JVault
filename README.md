# JVault

**JVault** is a lightweight, Git-inspired distributed version control system implemented from scratch in Java 21. It tracks file revisions using SHA-256 content-addressable storage, immutable snapshot trees, atomic JSON-backed staging, branching, safe checkouts, and an LCS line-by-line diff engine.

## Why I Built JVault
Modern version control tools like Git feel like magic until you build one yourself. I built JVault to deeply understand the internal data structures behind version control—specifically how content-addressable object stores deduplicate data, how directory snapshots form Merkle-like trees, how commits link into a directed acyclic graph (DAG), and how line-level diffs and atomic repository operations are engineered safely.

## Architecture (`Blob -> Tree -> Commit -> Ref`)
JVault models every repository snapshot using four layered primitives inside `.jvault/`:

1. **Blob (`Blob.java`):** Stores raw file bytes prefixed with `blob <size>\0`. Identical file contents always produce the same 64-character lowercase SHA-256 hash and are stored once under `.jvault/objects/<2-hex>/<62-hex>`.
2. **Tree (`Tree.java`, `TreeEntry.java`):** Represents a directory snapshot by sorting entries (`blob <hash> <name>` for files and `tree <hash> <name>` for subdirectories) and hashing the serialized listing.
3. **Commit (`Commit.java`):** Points to a root `Tree` hash, an optional `parent` commit hash, `author`, `timestamp`, and `message`.
4. **Refs & `HEAD` (`RefManager.java`):** Named branches live as files in `.jvault/refs/heads/<branch>` containing a commit hash. `.jvault/HEAD` either points symbolically (`ref: refs/heads/main`) or stores a raw commit hash directly when in **detached `HEAD`** mode.

```text
Working Directory
       │
       ▼  (jvault add / jvault rm)
Staging Index (.jvault/index - atomic JSON)
       │
       ▼  (jvault commit -m "...")
Object Store (.jvault/objects/<xx>/<62-hex>)
  Blob ──► Tree ──► Commit ◄── Ref (refs/heads/main) ◄── HEAD
```

## Features
- **Repository Initialization (`init`):** Creates `.jvault/` metadata safely without overwriting existing repositories.
- **Content-Addressable Object Store:** SHA-256 hashing with on-read integrity verification and atomic temp-file writes.
- **Staging & Tracked Deletion (`add`, `rm`):** Recursively stages files/directories (including Unicode names and spaces) and removes tracked files via `jvault rm`.
- **Snapshot Commits (`commit -m`):** Builds deterministic trees from `.jvault/index` and rejects empty or duplicate commits.
- **History & Status Inspection (`log`, `status`):** Walks commit ancestry and compares `HEAD`, index, and working directory states (including detached `HEAD`).
- **Branching & Atomic Checkouts (`branch`, `checkout`):** Safely switches branches or historical commits with conflict detection and rollback protection.
- **Line-by-Line Diff Engine (`diff`):** LCS diff supporting working tree, `--staged`, and `<commit1> <commit2>` comparisons with binary (`0x00`) and large-file safeguards.

## Technologies Used
- **Java 21** (`<maven.compiler.release>21</maven.compiler.release>`)
- **Apache Maven & Maven Wrapper (`mvnw` / `mvnw.cmd`)**
- **Jackson Databind** (atomic JSON staging index)
- **JUnit 5 & Maven Surefire** (automated test suite across 11 test classes)
- **GitHub Actions** (CI testing on Linux & Windows)

## Installation & Build Instructions
### Prerequisites
- **JDK 21** or higher (no global Maven installation required—uses `./mvnw` / `mvnw.cmd`)

### Clone & Build Executable JAR
```bash
git clone https://github.com
cd JVault
./mvnw clean package
```
*(On Windows Command Prompt, run `mvnw.cmd clean package` and use `jvault.cmd <command>`.)*

## CLI Commands & Examples

### 1. Initialize, Stage, Commit & Inspect Status
```bash
jvault init
jvault add Main.java
jvault commit -m "Initial commit"
jvault status
```
**Expected `jvault status` output (clean tree):**
```text
On branch main

Nothing to commit, working tree clean
```

### 2. Stage Modifications, Deletions & Untracked Files
```bash
jvault rm old_notes.txt
jvault status
```
**Expected `jvault status` output with mixed changes:**
```text
On branch main

Changes to be committed:
  deleted:    old_notes.txt

Changes not staged:
  modified:   Main.java

Untracked files:
  scratch.txt
```

### 3. Branching & Detached `HEAD` Checkout
```bash
# Create and switch to a feature branch
jvault branch feature
jvault checkout feature

# Checkout a specific older commit (detached HEAD)
jvault checkout 9e11bf04a8c12d34...
jvault status
# Output:
# HEAD detached at 9e11bf0

# Return to main
jvault checkout main
```

### 4. Compare Changes (`diff`)
```bash
jvault diff
jvault diff --staged
jvault diff main feature
```
## Design Decisions & Trade-offs
- **SHA-256 Object Hashing vs. Git's SHA-1:** JVault uses 64-character lowercase SHA-256 hashes (`<type> <size>\0<content>`) to avoid collision weaknesses while preserving deterministic content addressing.
- **Uncompressed Objects vs. Zlib Compression:** Objects are stored uncompressed under `.jvault/objects/` so repository internals can be inspected directly during debugging, trading slightly higher disk usage for clarity.
- **JSON Staging Index vs. Binary Index Format:** `.jvault/index` uses sorted JSON (`Jackson`) rather than a custom binary layout, keeping staging human-readable and simple to validate while enforcing atomic temp-file renames.
- **Dynamic Programming LCS Diff vs. Myers Diff:** `DiffEngine` uses an $O(m \cdot n)$ LCS table guarded by a 1 MB / 5,000-line cap and binary (`0x00`) detection, prioritizing straightforward, predictable line alignment over worst-case memory optimization on massive files.
- **Atomic Temp-Directory Checkouts:** `CheckoutCommand` materializes target blobs into `.jvault/checkout-tmp/` and backs up replaced tracked files before moving them into place, preventing half-applied working trees on failure.
-

## Current Limitations (Not Yet Supported)
To keep the core architecture focused and auditable, JVault intentionally does not yet support:
- **Remote repositories** (`clone`, `fetch`, `pull`, `push`)
- **Branch merging or rebasing** (`merge`, `rebase`, three-way conflict resolution)
- **Zlib object compression** (objects are stored uncompressed for inspectability)
- **`.jvaultignore` pattern rules** (only `.jvault/` itself is ignored automatically)
- **Symbolic links** (explicitly rejected for safety)
- **Executable/POSIX file permission bits** (blobs store raw content without mode metadata)

## Testing Instructions
Run the full JUnit 5 test suite using the Maven Wrapper:
```bash
./mvnw clean test
```
*(On Windows: `mvnw.cmd clean test`)*

## License
This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.