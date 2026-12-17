# File Search Engine

**A multithreaded, ranked local-document search engine built entirely in Java.**

![Java 17+](https://img.shields.io/badge/Java-17%2B-orange) ![Interface CLI](https://img.shields.io/badge/Interface-CLI-blue) ![Database None](https://img.shields.io/badge/Database-None-brightgreen) ![Tests 20](https://img.shields.io/badge/Tests-20%20passed-brightgreen)

File Search Engine recursively scans a selected directory, tokenizes UTF-8 text files using a pool of worker threads, builds an in-memory inverted index, and returns ranked keyword matches. A Trie provides prefix suggestions. No SQL, web server, external library, account or internet connection is required to run it.


## Contents

- [Features](#features) · [Quick start](#quick-start-windows) · [Terminal preview](#terminal-preview)
- [Interactive menu walkthrough (1–6)](#interactive-menu-walkthrough-16)
- [Real Windows execution results](#real-windows-execution-results)
- [Architecture](#architecture) · [Algorithms and data structures](#algorithms-and-data-structures)
- [Complexity summary](#complexity-summary) · [Project structure](#project-structure)
- [Testing](#verified-test-results) · [Limitations](#limitations-and-design-decisions) · [Interview preparation](#interview-preparation)

> **Core idea:** Scan once, index once, search many times. File contents are transformed into searchable maps and a prefix tree, so repeated searches do not reopen every document.

## Features

- Recursive indexing of nested directories, with configurable 1–32 indexing workers.
- Case-insensitive keyword search with ANY (OR) and ALL (AND) modes.
- Logarithmic TF-IDF relevance ranking and bounded top-K selection.
- Alphabetical vocabulary autocomplete using a Unicode-aware Trie.
- Interactive terminal menu and script-friendly one-shot commands.
- Index statistics: files indexed/skipped, read errors, vocabulary, postings, worker count and elapsed time.
- Safe snapshot refresh: queries see a complete old or new index, not partial updates.
- Size and extension filtering, malformed UTF-8 reporting and no symlink traversal.
- Dependency-free tests, sample documents, executable JAR and Windows/Linux scripts.

## Quick start (Windows)

Install Java 17 or newer if it is not already installed. In Command Prompt, check:

```bat
java -version
```

Extract the project ZIP, open Command Prompt in the extracted `File-Search-Engine` folder, then run:

```bat
run.bat
```

Or launch the prebuilt JAR directly:

```bat
java -jar dist\file-search-engine.jar
```

Choose **1**, enter a folder path (press Enter for the included `sample-data`), and enter a worker count (press Enter for the default). Choose **2** to search, **3** to require all keywords, **4** for prefix suggestions, or **5** for statistics. Choose **0** or press Ctrl+C to exit.

To rebuild from source (JDK required) and run tests:

```bat
build.bat
test.bat
```

The launch script uses the existing JAR if present. After modifying source, run `build.bat` before `run.bat`. No Maven installation is needed. Linux/macOS users can use `./run.sh`, `./build.sh`, and `./test.sh`.

## Command-line interface

```bat
run.bat index sample-data --threads 4
run.bat search sample-data "java multithreading" --limit 5
run.bat search sample-data "java cloud" --all --threads 4
run.bat suggest sample-data "cl" --limit 10
run.bat search "C:\Users\YourName\Documents" "machine learning" --threads 8
run.bat --help
```

Every one-shot command creates a fresh in-memory index. Interactive mode builds once and reuses the index until refreshed. `--limit` supports 1–1000 results (search) and 1–100 suggestions. The default worker count is the available CPU count capped at eight. Search matches whole tokens rather than arbitrary substrings; prefix suggestions are a separate command.

## Terminal preview

```text
+==========================================================+
|                    FILE SEARCH ENGINE                    |
|          JAVA / DSA / CONCURRENT LOCAL INDEXING           |
+==========================================================+

------------------------------------------------------------
 NO INDEX | Build one to begin
------------------------------------------------------------
 [1] Build / refresh index   [2] Search keywords (ANY)
 [3] Search keywords (ALL)   [4] Prefix suggestions
 [5] Index statistics        [6] Help
 [0] Exit
------------------------------------------------------------
 > Select:
```

See [recorded example output](docs/example-output.txt) and [interactive demo](docs/interactive-demo.txt) for actual program output.


## Interactive menu walkthrough (1–6)

The interactive CLI is a single session. Build an index first, then use options 2–5 against that same index. Option 6 provides instructions. The following small corpus makes each operation easy to understand, even if you are new to search engines.

### Example dataset

Create a folder called `demo-data` containing the following five UTF-8 text files. This teaching dataset is separate from the seven documents already included in `sample-data`.

| ID | File | File contents |
| :-- | :-- | :-- |
| 0 | `aws.txt` | AWS cloud computing |
| 1 | `java.txt` | Java OOP multithreading programming |
| 2 | `notes.txt` | Java Python programming |
| 3 | `python.txt` | Python machine learning |
| 4 | `threads.txt` | Java multithreading concurrency |

The IDs are illustrative: the real engine assigns IDs in worker-completion order. The ranking and file paths do not depend on those IDs.

```text
demo-data/
├── aws.txt
├── java.txt
├── notes.txt
├── python.txt
└── threads.txt
```

Run `java -jar dist\file-search-engine.jar` from the project root. The examples below use the actual menu labels and verified scores from the original JAR; timing varies between runs. Example terminal excerpts omit some repeated menu lines for readability.

### Option 1 — Build / refresh index

**Purpose:** Recursively scan a folder and build the searchable index in memory. Use this again after adding, deleting or editing documents, or to change the worker count.

```text
> Select: 1
 Folder [sample-data]: demo-data
 Worker threads [8]: 2
 Indexing files...
```

The default worker count depends on the CPU (up to eight); valid input is 1–32. The program filters unsupported files, reads the eligible UTF-8 documents concurrently, normalizes words to lowercase, counts their occurrences, and builds two structures: an inverted index and a Trie.

**Step A — Directory traversal**

```text
Folder
 ├── regular supported text file → candidate
 ├── subfolder → visit its children
 ├── unsupported / oversized file → skipped
 └── unreadable file → error report
```

**Step B — Tokenization and a private HashMap per file**

```text
java.txt: "Java OOP multithreading programming"
                  ↓ lowercase and split into tokens
[java, oop, multithreading, programming]
                  ↓ count occurrences
HashMap {java=1, oop=1, multithreading=1, programming=1}
```

**Step C — Merge worker maps into a nested HashMap (inverted index)**

```text
Map<String, Map<Integer, Integer>>

term                 document ID → frequency
─────────────────────────────────────────────
java              →  {1=1, 2=1, 4=1}
python            →  {2=1, 3=1}
multithreading    →  {1=1, 4=1}
programming       →  {1=1, 2=1}
aws               →  {0=1}
cloud             →  {0=1}
computing         →  {0=1}
concurrency       →  {4=1}
learning          →  {3=1}
machine           →  {3=1}
oop               →  {1=1}
```

The outer HashMap locates the term, the inner map holds document IDs and counts, and the document table maps IDs to paths. This example contains **11 unique terms and 16 postings**. A posting is one distinct term/file pair, not a count of every word occurrence.

```mermaid
flowchart LR
    A[File scanner] --> B[Fixed thread pool]
    B --> C[Worker 1: private map]
    B --> D[Worker 2: private map]
    C --> E[Single coordinator]
    D --> E
    E --> F[Nested HashMap]
    E --> G[Trie vocabulary]
    F --> H[Complete index snapshot]
    G --> H
```

**Why use threads?** Independent files can be parsed concurrently. The coordinator alone updates the shared index, so workers do not compete to modify the same HashMap. See [multithreading and thread safety](#6-multithreading-and-thread-safety) for implementation details.

### Option 2 — Search keywords (ANY / OR)

**Purpose:** Find files containing at least one distinct query term. This is useful when you want broader results.

```text
> Select: 2
 Keywords: java python

 [SEARCH RESULTS] java python | ANY | 4 shown | <time> ms
  1. 3.099     notes.txt
     Matched 2/2 distinct query terms
  2. 1.693     python.txt
     Matched 1/2 distinct query terms
  3. 1.405     java.txt
     Matched 1/2 distinct query terms
  4. 1.405     threads.txt
     Matched 1/2 distinct query terms
```

**How it works:** The engine looks up both words in the inverted index, accumulates TF-IDF scores and matched-term counts in HashMaps, and keeps the best results in a priority queue. ANY is conceptually a set union; the code implements this through the accumulation maps rather than a separate union call.

```text
java   → {java.txt, notes.txt, threads.txt}
python → {notes.txt, python.txt}

UNION  → {java.txt, notes.txt, threads.txt, python.txt}
```

The score for `notes.txt` is highest because both words contribute to its relevance. A score is a relative weight, **not a percentage**. `Matched 1/2` means one of two distinct query words was found, not 50% similarity. See the [ranking calculation](#3-logarithmic-tf-idf-ranking) below.

### Option 3 — Search keywords (ALL / AND)

**Purpose:** Find only files containing every distinct query term. Use this for a narrower search.

```text
> Select: 3
 Keywords: java python

 [SEARCH RESULTS] java python | ALL | 1 shown | <time> ms
  1. 3.099     notes.txt
     Matched 2/2 distinct query terms
```

```text
java   → {java.txt, notes.txt, threads.txt}
python → {notes.txt, python.txt}

INTERSECTION → {notes.txt}
```

| File | Contains java? | Contains python? | ANY | ALL |
| :-- | :--: | :--: | :--: | :--: |
| `java.txt` | Yes | No | Yes | No |
| `notes.txt` | Yes | Yes | Yes | Yes |
| `python.txt` | No | Yes | Yes | No |
| `threads.txt` | Yes | No | Yes | No |
| `aws.txt` | No | No | No | No |

In code, ALL keeps a candidate only when its matched-term count equals the number of distinct query terms. It does not require the words to be adjacent or in the same order. A one-word query gives the same matching files and rankings in ANY and ALL modes. Repeating a word in the query does not add extra weight because the query is deduplicated with a `LinkedHashSet`.

### Option 4 — Prefix suggestions (autocomplete)

**Purpose:** Suggest complete indexed words from their starting letters. This returns **words**, not filenames.

```text
> Select: 4
 Prefix: m

 [PREFIX SUGGESTIONS] m
 machine  |  multithreading
```

**Data structure:** Trie (prefix tree), using a `TreeMap<Integer, Node>` for sorted child edges and a terminal flag for complete words.

```text
(root)
 └── m                         ← entered prefix
     ├── a
     │   └── c ─ h ─ i ─ n ─ e *    machine
     └── u
         └── l ─ t ─ i ─ t ─ h ─ r ─ e ─ a ─ d ─ i ─ n ─ g *
                                      multithreading

* marks a complete word; each letter is a separate node.
```

The engine follows the `m` edge, then explores only that subtree with iterative Depth-First Search (DFS). A stack tracks the traversal; sorted child maps produce alphabetical suggestions. The interactive menu returns up to 10 words. Try `pro` to find `programming`.

**HashMap vs. TreeMap vs. Trie:** A HashMap is useful for fast exact term lookup; a TreeMap maintains sorted child edges; the Trie shares prefixes and makes prefix lookup convenient. They solve different problems.

### Option 5 — Index statistics

**Purpose:** Display the last completed index report without scanning files again. The report is stored as part of the current index snapshot.

```text
> Select: 5

 [INDEX REPORT]
 Folder            <project>/demo-data
 Indexed files     5
 Skipped files     0
 Read/walk errors  0
 Unique terms      11
 Posting entries   16
 Worker threads    2
 Elapsed           <time> ms
```

| Field | Meaning in this example |
| :-- | :-- |
| Indexed files | Five documents were successfully parsed. |
| Skipped files | Zero if the directory contains only the five supported files. |
| Read/walk errors | Zero file-reading or traversal failures. |
| Unique terms | Eleven different normalized words. |
| Posting entries | Sixteen distinct word-to-document associations. |
| Worker threads | Two configured workers in the fixed thread pool. |
| Elapsed | Time measured during the last index build, not the statistics command. |

Option 1 changes the index and its statistics; option 5 only reads the saved report. It is useful for comparing repeated builds with different thread counts.

### Option 6 — Help

**Purpose:** Show the usage instructions, supported input, and one-shot CLI commands. No index is needed to use Help, and it does not change your current index.

```text
> Select: 6

File Search Engine | Java 17+
  java -jar dist/file-search-engine.jar
  java -jar dist/file-search-engine.jar index <folder> [--threads N]
  java -jar dist/file-search-engine.jar search <folder> <query> [--all] [--limit N] [--threads N]
  java -jar dist/file-search-engine.jar suggest <folder> <prefix> [--limit N] [--threads N]

 UTF-8 text and source files only (up to 2 MiB each).
 ANY matches at least one keyword; ALL requires every keyword.
 Search is case-insensitive; suggestions use indexed word prefixes.
 The index is in memory; refresh after editing files.
 Use 0 or Ctrl+C to exit.
```

For example, the following command builds an index and returns up to five matching files without opening the interactive menu:

```bat
java -jar dist\file-search-engine.jar search demo-data "java python" --limit 5 --threads 2
```

### Menu reference

| Option | Input | Output | Main implementation |
| :--: | :-- | :-- | :-- |
| 1 | Folder and worker count | New index + report | Traversal, HashMaps, Trie, ExecutorService |
| 2 | Keywords | Ranked OR matches | Posting lookup, accumulation, TF-IDF, heap |
| 3 | Keywords | Ranked AND matches | Match-count filter, TF-IDF, heap |
| 4 | Prefix | Alphabetical words | Trie, TreeMap, iterative DFS |
| 5 | None | Last index report | Stored `Stats` record |
| 6 | None | CLI usage and help | Static instructions |

## Real Windows execution results

The following results were reported by the project user while indexing the original project folder on Windows. The absolute personal path has been shortened to `<project>`. These measurements predate this documentation update; adding a new README or image changes the files available to the scanner and may change index statistics.

### Indexing with 2 vs. 8 worker threads

| Metric | 2 threads | 8 threads |
| :-- | --: | --: |
| Indexed files | 23 | 23 |
| Skipped files | 2 | 2 |
| Read/walk errors | 0 | 0 |
| Unique terms | 1,116 | 1,116 |
| Posting entries | 2,180 | 2,180 |
| Elapsed | **29 ms** | **36 ms** |

<p align="center">
  <img src="docs/images/worker-threads.png" alt="Illustration of 23 files distributed approximately across eight worker threads" width="720">
</p>

*Eight-worker illustration supplied by the project user. File counts are approximate, not measured assignments; the fixed thread pool dynamically schedules available work.*

```text
2 workers    [=============================]        29 ms
8 workers    [====================================] 36 ms
             Lower is better
```

The eight-worker run took 7 ms longer (about 24.1% more elapsed time than the two-worker run). More threads can introduce scheduling overhead, disk contention and coordination costs. With only 23 files, the added overhead may outweigh the benefit. JVM warm-up and OS caching can also influence timings. These two individual runs do not establish a reliable speedup or optimal worker count. Repeat each setting several times and compare median times on the same unchanged corpus.

### Why were two files skipped?

The original archive includes two files that do not pass the text-extension filter: `dist/file-search-engine.jar` (binary Java archive) and `.gitignore` (unsupported extension). These are the expected skipped files if the user's folder matches the original archive. The CLI reports the total skipped count, not their individual names, so the exact local files cannot be established from the report alone. Read errors are reported separately.

Supported extensions:

```text
txt md csv tsv log json xml yaml yml java py js ts html css sql
properties ini cfg sh bat rst
```

Files larger than 2 MiB and non-regular files are also skipped. Symlinks are not followed. Malformed UTF-8 or a failure during reading is counted as an error.

### Searching for `main`

The user searched the same 23-file index twice: ANY returned six files in **0.645 ms**, and ALL returned the same six in **0.423 ms**. Because there was only one query term, both modes had the same matching condition.

| Rank | Relative file path | Relevance | Matched terms |
| --: | :-- | --: | :--: |
| 1 | `build.bat` | 6.576 | 1/1 |
| 2 | `build.sh` | 4.684 | 1/1 |
| 3 | `README.md` | 3.779 | 1/1 |
| 4 | `src/main/java/filesearch/Main.java` | 3.779 | 1/1 |
| 5 | `sample-data/engineering/Example.java` | 2.232 | 1/1 |
| 6 | `src/test/java/filesearch/SearchEngineTest.java` | 2.232 | 1/1 |

Why does `build.bat` rank above `Main.java`? The engine ranks **file contents**, not filename similarity. For a single term, IDF is constant across matching files, so higher term frequency produces a higher score. Using the reported 23 documents and six matches, `IDF(main) = 1 + ln(24 / 7) ≈ 2.232`. The displayed 6.576 score is consistent with seven occurrences (`(1 + ln(7)) × 2.232 ≈ 6.576`). Scores are not confidence percentages. The timing difference does not show that ALL is inherently faster than ANY.

## Architecture

```mermaid
flowchart TD
    A[CLI: directory and worker count] --> B[Recursive file traversal]
    B --> C[Filter by type and size]
    C --> D[ExecutorService: bounded in-flight tasks]
    D --> E[Workers: read UTF-8 and tokenize]
    E --> F[Coordinator: merge word counts]
    F --> G[Inverted index: term to document frequencies]
    F --> H[Trie: indexed vocabulary]
    G --> I[Query: ANY or ALL]
    I --> J[TF-IDF score accumulation]
    J --> K[Min-heap of best K results]
    K --> L[Ranked CLI output]
    H --> M[Prefix suggestions]
```

## Algorithms and data structures

### 1. Directory traversal and tokenization

`Files.walkFileTree` recursively visits directories and regular files. The scanner does not follow symbolic links. Only supported extensions and files up to 2 MiB are selected. A regular expression extracts Unicode letters/numbers and subsequent letters/numbers/marks/underscores; tokens are lowercased using `Locale.ROOT`. Punctuation separates words. There is no stemming, stop-word removal, phrase matching or fuzzy search.

Example: `Java, JAVA and Python!` becomes `java`, `java`, `and`, `python`. A HashMap counts each term: `{java=2, and=1, python=1}`.

### 2. Inverted index (HashMap)

A naive search opens every file for every query. An inverted index instead maps a word to the documents containing it and their term frequencies:

| Word | Posting map (document → count) |
|---|---|
| java | A → 3, B → 1 |
| python | B → 2 |
| cloud | C → 1 |

In Java: `Map<String, Map<Integer, Integer>>`. The outer HashMap finds a term; the inner HashMap provides the posting list as a map of document IDs to term counts. A separate document table maps IDs to paths. A query visits the relevant postings, not every file. Average HashMap lookup is O(1), assuming good hashing. ANY includes files matching at least one distinct query word; ALL filters to files matching every distinct query word.

### 3. Logarithmic TF-IDF ranking

The implementation ranks documents using a simple, non-normalized TF-IDF variant:

```
TF(t,d)  = 1 + ln(frequency(t,d))
IDF(t)   = 1 + ln((N + 1) / (df(t) + 1))
score(d) = sum(TF(t,d) * IDF(t)) for matched distinct query terms
```

`N` is the number of indexed documents, and `df` is the number containing the term. More occurrences increase a document's score, while rare words carry more weight. The log dampens repetitive terms; smoothing avoids division by zero. For the example above, N=3, df(java)=2, and IDF≈1.288. Document A's java score is about 2.702; B's is about 1.288. A ranks first. Scores are relative weights, not confidence or percentages. Equal scores are ordered by matched-term count and then path. This is not cosine-normalized TF-IDF or BM25; long/repetitive documents can still have an advantage.

### 4. Trie (prefix tree) and iterative DFS

A Trie shares common prefixes across vocabulary words. Each node has a `TreeMap<Integer, Node>` of Unicode code-point edges. The terminal flag identifies complete words. For example, `java`, `javascript`, and `jar` share `j` and `a`:

```text
(root)
└── j
    └── a
        ├── r *                jar
        └── v
            └── a *            java
                └── s ─ c ─ r ─ i ─ p ─ t *   javascript
```

Typing `ja` follows the two prefix edges, then a depth-first traversal returns `jar`, `java`, `javascript` (if these are in the corpus). An explicit stack implements DFS rather than recursive calls; sorted child maps make output deterministic. For prefix length L, navigation takes O(L log D) with D the maximum number of child edges; enumeration depends on nodes visited and characters returned. The Trie trades extra memory for convenient prefix lookup.

### 5. Priority queue (bounded min-heap)

Search may match many documents. Instead of sorting every match, the engine holds at most K best results in a `PriorityQueue` whose root is the worst retained hit. When a better candidate arrives, the root is removed and the new hit inserted. The final K entries are sorted in descending rank.

**Visual example — retain the best three candidates:**

```text
Incoming scores: 3.099, 1.693, 1.405, 1.405

        1.405  ← worst retained hit (root)
       /     \
   3.099     1.693

New candidate: 1.405
If it is not better under the full comparator, discard it.
If it is better (including tie-breaks), replace the root.

Final output: 3.099 → 1.693 → 1.405
```

A heap is **not a fully sorted list**. It keeps the worst retained result accessible at the root, then the final selected results are sorted for display. Scores shown here correspond to the five-file example; the heap shape is illustrative.

For M matched candidates, selection takes O(M log K) time (O(M) for K=1) and O(K) extra heap space; final sorting is O(K log K). Score accumulation still needs O(M) memory. For K much smaller than M, this avoids a full O(M log M) sort.

### 6. Multithreading and thread safety

An `ExecutorService` creates a fixed pool of workers. Each reads a file and builds a private word-frequency HashMap. An `ExecutorCompletionService` delivers completed tasks to a single coordinator; at most twice the worker count is submitted but unfinished, limiting queued parsing work. The coordinator alone modifies the shared index, avoiding concurrent writes and lock contention. When indexing finishes, a `volatile` reference publishes the complete snapshot. Subsequent concurrent searches read this snapshot without writing to it. Refresh is synchronized, and a failed refresh leaves the old snapshot available. A `finally` block shuts down the executor.

```java
ExecutorService pool = Executors.newFixedThreadPool(workers);
CompletionService<Parsed> completed = new ExecutorCompletionService<>(pool);
int window = workers * 2;
```

| Configured workers | Maximum submitted but unfinished tasks | What changes |
| --: | --: | :-- |
| 2 | 4 | Up to two files being parsed concurrently |
| 8 | 16 | Up to eight files being parsed concurrently |

The candidate list is discovered first; the bounded window limits pending parsing tasks, not the size of that list. A worker picks up the next task when available. A file is not split across workers.

Parallelism can improve throughput on independent files, but disk speed, CPU count, file size and JVM warm-up affect the result. More threads are not automatically faster.

## Complexity summary

Let F = files discovered, B = bytes read, T = token occurrences, V = distinct terms, P = total distinct term/document postings, Q = posting entries visited by a query, M = matched documents, K = requested results, and C = total characters in unique terms.

| Operation | Time | Additional / retained space |
|---|---|---|
| Discover and sort paths | O(F log F) comparisons plus directory I/O | O(F) |
| Read, tokenize and index | Typically O(B + T) expected, plus file I/O and Trie construction | O(V + P + F), plus term/path strings and temporary worker maps |
| Build Trie | O(C log D) | O(C) nodes/edges at most |
| Search and score | Expected O(Q + M) excluding heap | O(M) |
| Select and sort top K | O(M log K + K log K), K > 1 | O(K) |

These are simplified asymptotic models, ignoring string-comparison and allocation overhead. The full index stays in RAM; a very large vocabulary or millions of postings can require more memory.

## Project structure

```text
File-Search-Engine/
├── src/
│   ├── main/java/filesearch/
│   │   ├── Main.java              # CLI and input validation
│   │   ├── SearchEngine.java      # Indexing, threads, scoring, top-K
│   │   ├── Tokenizer.java         # Unicode tokenization and counts
│   │   └── Trie.java              # Prefix lookup and iterative DFS
│   └── test/java/filesearch/
│       └── SearchEngineTest.java  # Dependency-free integration tests
├── dist/file-search-engine.jar    # Prebuilt Java 17-compatible executable
├── sample-data/                   # Seven example documents
├── docs/
│   ├── images/worker-threads.png  # Worker allocation illustration
│   ├── test-results.txt           # Recorded test run
│   ├── example-output.txt         # Recorded command demo
│   └── interactive-demo.txt       # Recorded CLI demo
├── build.bat / run.bat / test.bat # Windows
├── build.sh / run.sh / test.sh    # Linux / macOS
├── .github/workflows/ci.yml       # Windows + Linux CI on push
├── .gitignore
└── README.md
```

## OOP and engineering skills

- Encapsulation: the internal index and Trie nodes are private; results are returned as read-only records/lists.
- Separation of concerns: CLI, tokenization, search engine, Trie and tests have distinct responsibilities.
- Abstraction: callers use `build`, `search`, `suggest` and `stats` without knowing the internal storage layout.
- Concurrency: executor pools, task completion, safe publication, synchronized refresh and resource cleanup.
- Testing: edge cases, rankings, Unicode, concurrency, refresh and large synthetic corpus.

## Verified test results

The included suite passed **20 checks**, including a 3,000-document synthetic corpus with 30 expected rare-keyword matches and 50 simultaneous read-only search requests. The recorded synthetic corpus was generated from short text files; the measured indexing time is environment-specific, not a production benchmark or speedup claim. See [test-results.txt](docs/test-results.txt). Built and tested on Linux with JDK 21 targeting Java 17. Windows launch scripts are provided but were not executed in a Windows environment during preparation. GitHub Actions is configured for future CI runs; it has not been run here.

## Limitations and design decisions

- Indexing uses local RAM only; the index is not saved on disk. Refresh or restart rebuilds it.
- Reads UTF-8 text and selected source files only, up to 2 MiB per file. PDF, DOCX, images, archives and binary data are not parsed. A `.sql` file is merely searchable text, not a database connection.
- Searches file content, not filename; punctuation splits words, and there is no phrase or semantic search.
- No live file watcher, GUI, SQL, Spring Boot or cloud deployment is included. Files changed after indexing require refresh.
- Indexing ordinary local folders is intended; avoid scanning sensitive directories. The tool does not upload file contents. It does not provide sandbox isolation against malicious concurrent filesystem changes.
- The CLI uses plain text for predictable Windows compatibility. Ranking prioritizes simplicity over the more advanced BM25 algorithm.

## Interview preparation

1. **Why not scan all files for each query?** Indexing does the expensive parsing once; lookup traverses relevant postings.
2. **Why use a Trie and a HashMap?** The HashMap supports exact term lookup; the Trie supports prefix enumeration.
3. **Why use a priority queue?** It retains top K matches without sorting every candidate.
4. **How did you avoid race conditions?** Private worker maps, one merging thread, and publication of a complete read-only snapshot.
5. **How could you improve this?** Add index persistence, BM25, file watching, PDF parsing and performance benchmarking on realistic data.

Suggested résumé bullet (after you understand and verify the project yourself):

> Developed a multithreaded Java CLI file search engine using inverted indexing, TF-IDF ranking, Trie autocomplete and bounded priority-queue retrieval; validated functionality on 3,000 synthetic documents and concurrent queries.

## Next steps

Try indexing your own non-sensitive documents. Compare `--threads 1`, `--threads 4` and `--threads 8` on the same corpus over several warmed-up runs, recording the median elapsed time and memory usage. Do not claim a measured parallel speedup until you have these results.
