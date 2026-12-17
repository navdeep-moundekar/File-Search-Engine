package filesearch;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;

/** Worker threads tokenize independent files. Only the coordinator builds the index. */
public final class SearchEngine {
    public static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> EXTENSIONS = Set.of("txt", "md", "csv", "tsv", "log", "json", "xml", "yaml", "yml", "java", "py", "js", "ts", "html", "css", "sql", "properties", "ini", "cfg", "sh", "bat", "rst");
    public record Stats(Path root, int indexed, int skipped, int errors, int terms, int postings, int workers, long millis, List<String> warnings) {}
    public record Hit(Path path, double score, int matchedTerms, int queryTerms) {}
    private record Parsed(Path path, Map<String,Integer> counts, String error) {}
    private record Snapshot(Stats stats, List<Path> docs, Map<String,Map<Integer,Integer>> index, Trie trie) {}
    private volatile Snapshot snapshot;
    public Optional<Stats> stats() { return Optional.ofNullable(snapshot).map(Snapshot::stats); }

    /** Build a fresh snapshot; existing readers keep the previous complete index. */
    public synchronized Stats build(Path input, int workers) throws IOException, InterruptedException {
        if (workers < 1 || workers > 32) throw new IllegalArgumentException("Workers must be 1–32.");
        Path root = input.toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Not a directory: " + root);
        long start = System.nanoTime();
        var candidates = new ArrayList<Path>();
        var warnings = new ArrayList<String>();
        int[] skipped = {0}, errors = {0};
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (!attrs.isRegularFile() || !supported(file) || attrs.size() > MAX_BYTES) skipped[0]++;
                else candidates.add(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path file, IOException ex) {
                errors[0]++; warn(warnings, root.relativize(file) + ": " + ex.getMessage());
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException ex) {
                if (ex != null) { errors[0]++; warn(warnings, root.relativize(dir) + ": " + ex.getMessage()); }
                return FileVisitResult.CONTINUE;
            }
        });
        candidates.sort(Comparator.comparing(Path::toString));
        var docs = new ArrayList<Path>();
        Map<String, Map<Integer,Integer>> index = new HashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CompletionService<Parsed> completed = new ExecutorCompletionService<>(pool);
        try {
            int next = 0, pending = 0;
            int window = workers * 2;
            while (next < candidates.size() || pending > 0) {
                while (next < candidates.size() && pending < window) {
                    Path file = candidates.get(next++);
                    completed.submit(() -> parse(file)); pending++;
                }
                Parsed doc;
                try { doc = completed.take().get(); }
                catch (ExecutionException e) { throw new IOException("Index worker failed", e.getCause()); }
                pending--;
                if (doc.error() != null) { errors[0]++; warn(warnings, root.relativize(doc.path()) + ": " + doc.error()); continue; }
                int id = docs.size(); docs.add(root.relativize(doc.path()));
                doc.counts().forEach((term, freq) -> index.computeIfAbsent(term, k -> new HashMap<>()).put(id, freq));
            }
        } finally { pool.shutdownNow(); }
        Trie trie = new Trie();
        int postings = 0;
        for (var entry : index.entrySet()) { trie.add(entry.getKey()); postings += entry.getValue().size(); }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        Stats stats = new Stats(root, docs.size(), skipped[0], errors[0], index.size(), postings, workers, millis, List.copyOf(warnings));
        // No mutable index reference escapes; no writes occur after publication.
        snapshot = new Snapshot(stats, List.copyOf(docs), index, trie);
        return stats;
    }
    private static void warn(List<String> warnings, String msg) { if (warnings.size() < 10) warnings.add(msg); }
    private static boolean supported(Path file) {
        String name = file.getFileName().toString(); int dot = name.lastIndexOf('.');
        return dot >= 0 && EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }
    private static Parsed parse(Path file) {
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes((int) MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) return new Parsed(file, Map.of(), "File exceeded size limit while reading");
            String content = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            return new Parsed(file, Tokenizer.frequencies(content), null);
        } catch (IOException | SecurityException e) { return new Parsed(file, Map.of(), e.getClass().getSimpleName() + ": " + e.getMessage()); }
    }
    private Snapshot requireIndex() {
        Snapshot current = snapshot;
        if (current == null) throw new IllegalStateException("Build an index first.");
        return current;
    }
    /** OR search; AND mode requires every distinct query term. */
    public List<Hit> search(String query, boolean all, int limit) {
        if (limit < 1 || limit > 1000) throw new IllegalArgumentException("Result limit must be 1–1000.");
        Snapshot s = requireIndex();
        Set<String> terms = new LinkedHashSet<>(Tokenizer.words(query));
        if (terms.isEmpty()) return List.of();
        Map<Integer, Double> scores = new HashMap<>();
        Map<Integer, Integer> matches = new HashMap<>();
        for (String term : terms) {
            Map<Integer,Integer> posting = s.index().get(term);
            if (posting == null) { if (all) return List.of(); else continue; }
            double idf = 1 + Math.log((s.docs().size() + 1.0) / (posting.size() + 1.0));
            posting.forEach((id, tf) -> {
                scores.merge(id, (1 + Math.log(tf)) * idf, Double::sum);
                matches.merge(id, 1, Integer::sum);
            });
        }
        Comparator<Hit> bestFirst = Comparator.comparingDouble(Hit::score).reversed()
                .thenComparing(Comparator.comparingInt(Hit::matchedTerms).reversed()).thenComparing(h -> h.path().toString());
        PriorityQueue<Hit> top = new PriorityQueue<>(bestFirst.reversed());
        scores.forEach((id, score) -> {
            int count = matches.get(id);
            if (all && count != terms.size()) return;
            Hit hit = new Hit(s.docs().get(id), score, count, terms.size());
            if (top.size() < limit) top.add(hit);
            else if (bestFirst.compare(hit, top.peek()) < 0) { top.poll(); top.add(hit); }
        });
        var result = new ArrayList<>(top); result.sort(bestFirst); return List.copyOf(result);
    }
    public List<String> suggest(String prefix, int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Suggestion limit must be 1–100.");
        var words = Tokenizer.words(prefix);
        return words.size() == 1 ? requireIndex().trie().suggest(words.get(0), limit) : List.of();
    }
}
