# JVault

**JVault** is a lightweight, Git-inspired distributed version control system (VCS) implemented from scratch in Java 21. It tracks file revisions using SHA-256 content-addressable storage, immutable snapshot trees, JSON-backed staging, branching, safe checkouts, and an LCS line-by-line diff engine.

## Why I Built JVault
Modern version control tools like Git feel like magic until you build one yourself. I built JVault to deeply understand the internal data structures behind version control—specifically how content-addressable object stores deduplicate data, how directory snapshots are represented as Merkle-like trees, how commits form a directed acyclic graph (DAG) via parent pointers, and how line-level diffs are computed algorithmically.

## Features
- **Repository Initialization (`init`):** Creates the `.jvault/` metadata structure (`objects/`, `refs/heads/main`, `HEAD`, `index`, `config`) without overwriting existing repositories.
- **Content-Addressable Object Storage:** Hashes blobs, trees, and commits using SHA-256 and stores them in two-character sharded directories (`.jvault/objects/<2-hex>/<62-hex>`), automatically deduplicating identical files.
- **Staging Area (`add`):** Recursively stages individual files, directories, and filenames with spaces into a formatted JSON `.jvault/index` while ignoring `.jvault/`.
- **Snapshot Commits (`commit`):** Builds hierarchical `Tree` objects bottom-up from the staging index and creates immutable `Commit` objects linked via parent hashes, rejecting empty or unchanged commits.
- **History & Status Inspection (`log`, `status`):** Walks commit ancestry from `HEAD` backward and compares `HEAD`, staging index, and working directory states to report staged, unstaged, and untracked changes.
- **Branching & Safe Checkouts (`branch`, `checkout`):** Supports creating/listing branches, switching branches, and detached `HEAD` commit checkouts while blocking operations that would overwrite uncommitted or untracked files.
- **Line-by-Line Diff Engine (`diff`):** Uses a Longest Common Subsequence (LCS) dynamic programming algorithm to compare working files vs. index, staged changes (`--staged`), and any two commits or branches.

## Technologies Used
- **Language:** Java 21
- **Build & Dependency Management:** Apache Maven
- **Serialization:** Jackson Databind (`jackson-databind`) for JSON staging index persistence
- **Cryptography:** Java `MessageDigest` (SHA-256)
- **Testing:** JUnit 5 (`junit-jupiter`) & Maven Surefire

## Architecture Diagram
```text
Working Directory
       │
       ▼  (jvault add)
Staging Index (.jvault/index - JSON)
       │
       ▼  (jvault commit)
Object Store (.jvault/objects/<xx>/<62-hex>)
 ├── Blob   ──► "blob <size>\0<raw-bytes>"
 ├── Tree   ──► "tree <size>\0<type> <hash> <name>\n..."
 └── Commit ──► "commit <size>\0tree: <hash>\nparent: <hash>\n..."
       ▲
       │
Refs & HEAD (.jvault/HEAD -> refs/heads/main)
```

## Installation Instructions
### Prerequisites
- Java Development Kit (**JDK 21** or higher)
- **Apache Maven 3.8+**

### Clone & Build
```bash
git clone https://github.com<your-username>/JVault.git
cd JVault
mvn clean compile dependency:copy-dependencies
```

## CLI Commands & Examples
*(Assuming `JV` alias points to `java -cp "target/classes;target/dependency/*" com.jvault.Main`)*

```bash
# 1. Initialize a new repository
jvault init

# 2. Stage files or entire directories
jvault add Main.java
jvault add .

# 3. Check repository status
jvault status

# 4. Commit staged snapshot
jvault commit "Initial commit"

# 5. View commit history
jvault log

# 6. Create, list, and switch branches
jvault branch feature
jvault branch
jvault checkout feature

# 7. Compare changes (working dir, --staged, or two commits/branches)
jvault diff
jvault diff --staged
jvault diff main feature
```

## How Object Storage Works
Every object stored in `.jvault/objects/` is prefixed with a canonical header (`<type> <byte-length>\0`) before computing its 64-character SHA-256 hash:
- **Blobs** store raw file contents. Two identical files produce the exact same hash and share a single object file on disk.
- **Trees** map sorted file and subdirectory names to `blob` and nested `tree` hashes, producing deterministic directory hashes.
- **Commits** record a root `tree` hash, an optional `parent` commit hash, `author`, `timestamp`, and `message`.

## Testing Instructions
Run the automated JUnit 5 test suite using Maven:
```bash
mvn clean test
```
Tests run inside isolated `@TempDir` directories and verify hashing, blob round-trips, repository initialization safety, staging, commits, branching, checkout overwrite protection, and LCS diffing.

## Future Improvements
- **Zlib Compression:** Compress stored objects with `DeflaterOutputStream` / `InflaterInputStream` to reduce disk usage.
- **Three-Way Merge (`jvault merge`):** Implement common ancestor detection and automatic/conflict-marked branch merging.
- **`.jvaultignore` Support:** Allow custom glob rules to exclude build artifacts and temporary files during `jvault add .` and `jvault status`.
-