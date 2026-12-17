package filesearch;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Main {
    private static final int DEFAULT_WORKERS = Math.min(8, Math.max(1, Runtime.getRuntime().availableProcessors()));
    private static final String LINE = "------------------------------------------------------------";
    public static void main(String[] args) {
        try {
            if (args.length == 0) interactive();
            else command(args);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); System.err.println("Interrupted."); System.exit(130); }
        catch (Exception e) { System.err.println("Error: " + e.getMessage()); System.exit(1); }
    }
    private static void banner() {
        System.out.println("\n+==========================================================+");
        System.out.println("|                    FILE SEARCH ENGINE                    |");
        System.out.println("|          JAVA / DSA / CONCURRENT LOCAL INDEXING           |");
        System.out.println("+==========================================================+");
    }
    private static void command(String[] a) throws Exception {
        if (a[0].equals("--help") || a[0].equals("help")) { usage(); return; }
        if (!Set.of("search", "suggest", "index").contains(a[0]) || a.length < 2) { usage(); throw new IllegalArgumentException("Invalid command."); }
        int workers = DEFAULT_WORKERS, limit = 10; boolean all = false;
        boolean indexOnly = a[0].equals("index");
        if (!indexOnly && a.length < 3) throw new IllegalArgumentException("Provide a query or prefix.");
        for (int i = indexOnly ? 2 : 3; i < a.length; i++) {
            switch (a[i]) {
                case "--threads" -> workers = number(a, ++i, "threads");
                case "--limit" -> { if (indexOnly) throw new IllegalArgumentException("--limit requires search or suggest."); limit = number(a, ++i, "limit"); }
                case "--all" -> { if (!a[0].equals("search")) throw new IllegalArgumentException("--all requires search."); all = true; }
                default -> throw new IllegalArgumentException("Unknown option: " + a[i]);
            }
        }
        SearchEngine engine = new SearchEngine(); banner(); printStats(engine.build(path(a[1]), workers));
        if (a[0].equals("search")) printHits(engine, a[2], all, limit);
        if (a[0].equals("suggest")) printSuggestions(engine, a[2], limit);
    }
    private static int number(String[] a, int i, String name) { if (i >= a.length) throw new IllegalArgumentException("Missing " + name); return Integer.parseInt(a[i]); }
    private static void usage() {
        System.out.println("File Search Engine | Java 17+\n  java -jar dist/file-search-engine.jar\n  java -jar dist/file-search-engine.jar index <folder> [--threads N]\n  java -jar dist/file-search-engine.jar search <folder> <query> [--all] [--limit N] [--threads N]\n  java -jar dist/file-search-engine.jar suggest <folder> <prefix> [--limit N] [--threads N]");
    }
    private static Path path(String raw) {
        String value = raw.strip(); if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length()-1);
        if (value.isBlank()) throw new IllegalArgumentException("Folder cannot be empty."); return Path.of(value);
    }
    private static String ask(BufferedReader in, String message) throws IOException {
        System.out.print(message); System.out.flush(); String value = in.readLine(); if (value == null) throw new EOFException(); return value.strip();
    }
    private static void interactive() throws Exception {
        var in = new BufferedReader(new InputStreamReader(System.in)); var engine = new SearchEngine(); banner();
        while (true) {
            System.out.println("\n" + LINE);
            System.out.println(engine.stats().map(s -> " INDEX READY | " + s.indexed() + " files | " + s.terms() + " terms | " + s.root()).orElse(" NO INDEX | Build one to begin"));
            System.out.println(LINE + "\n [1] Build / refresh index   [2] Search keywords (ANY)\n [3] Search keywords (ALL)   [4] Prefix suggestions\n [5] Index statistics        [6] Help\n [0] Exit\n" + LINE);
            try {
                switch (ask(in, " > Select: ")) {
                    case "1" -> { String dir = ask(in, " Folder [sample-data]: "); String count = ask(in, " Worker threads [" + DEFAULT_WORKERS + "]: ");
                        System.out.println(" Indexing files... "); printStats(engine.build(path(dir.isEmpty()?"sample-data":dir), count.isEmpty()?DEFAULT_WORKERS:Integer.parseInt(count))); }
                    case "2" -> printHits(engine, ask(in," Keywords: "), false, 10);
                    case "3" -> printHits(engine, ask(in," Keywords: "), true, 10);
                    case "4" -> printSuggestions(engine, ask(in," Prefix: "), 10);
                    case "5" -> printStats(engine.stats().orElseThrow(() -> new IllegalStateException("Build an index first.")));
                    case "6" -> { usage(); System.out.println("\n UTF-8 text and source files only (up to 2 MiB each).\n ANY matches at least one keyword; ALL requires every keyword.\n Search is case-insensitive; suggestions use indexed word prefixes.\n The index is in memory; refresh after editing files.\n Use 0 or Ctrl+C to exit."); }
                    case "0" -> { System.out.println("\n Session ended. Goodbye!"); return; }
                    default -> System.out.println(" Choose a menu number from 0 to 6.");
                }
            } catch (EOFException e) { return; }
            catch (IOException | IllegalArgumentException | IllegalStateException e) { System.out.println(" [!] " + e.getMessage()); }
        }
    }
    private static void printStats(SearchEngine.Stats s) {
        System.out.println("\n [INDEX REPORT]\n " + LINE);
        System.out.printf(Locale.ROOT," %-17s %s%n %-17s %,d%n %-17s %,d%n %-17s %,d%n %-17s %,d%n %-17s %,d%n %-17s %d%n %-17s %,d ms%n", "Folder",s.root(),"Indexed files",s.indexed(),"Skipped files",s.skipped(),"Read/walk errors",s.errors(),"Unique terms",s.terms(),"Posting entries",s.postings(),"Worker threads",s.workers(),"Elapsed",s.millis());
        s.warnings().forEach(w -> System.out.println(" [!] " + w));
        if (s.errors() > s.warnings().size()) System.out.println(" [!] Additional errors omitted.");
    }
    private static void printHits(SearchEngine engine, String q, boolean all, int limit) {
        long start = System.nanoTime(); var hits = engine.search(q, all, limit); double ms = (System.nanoTime()-start)/1e6;
        System.out.printf(Locale.ROOT,"%n [SEARCH RESULTS] %s | %s | %d shown | %.3f ms%n", q, all?"ALL":"ANY",hits.size(),ms);
        System.out.println(LINE);
        if (hits.isEmpty()) System.out.println(" No matching files. Try another keyword or ANY mode.");
        for (int i=0;i<hits.size();i++) { var h=hits.get(i); System.out.printf(Locale.ROOT," %2d. %-8.3f  %s%n     Matched %d/%d distinct query terms%n",i+1,h.score(),h.path(),h.matchedTerms(),h.queryTerms()); }
        System.out.println(LINE + "\n Scores are relevance weights, not percentages.");
    }
    private static void printSuggestions(SearchEngine engine, String p, int limit) {
        var words = engine.suggest(p,limit); System.out.println("\n [PREFIX SUGGESTIONS] " + p + "\n " + (words.isEmpty()?"No suggestions.":String.join("  |  ", words)));
    }
}
