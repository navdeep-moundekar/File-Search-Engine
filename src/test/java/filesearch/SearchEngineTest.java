package filesearch;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Dependency-free integration tests; throws AssertionError on failure. */
public final class SearchEngineTest {
    private static int passed;
    static void check(String name, boolean ok) { if (!ok) throw new AssertionError(name); passed++; System.out.println("PASS " + name); }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("file-search-test-");
        try {
            Files.createDirectories(root.resolve("nested"));
            Files.writeString(root.resolve("a.txt"),"Java java JAVA threading café");
            Files.writeString(root.resolve("b.md"),"java cloud");
            Files.writeString(root.resolve("nested/c.txt"),"threading cloud java");
            Files.writeString(root.resolve("d.txt"),"cloud storage");
            Files.writeString(root.resolve("ignore.pdf"),"java");
            Files.write(root.resolve("bad.txt"),new byte[]{(byte)0xC3,0x28});
            Files.write(root.resolve("large.txt"),new byte[(int)SearchEngine.MAX_BYTES+1]);
            SearchEngine e = new SearchEngine();
            boolean noIndex=false; try { e.search("java",false,10); } catch (IllegalStateException ex) { noIndex=true; }
            check("search before indexing rejected",noIndex);
            var s=e.build(root,4);
            check("recursive index, skips and malformed UTF-8",s.indexed()==4 && s.skipped()==2 && s.errors()==1);
            var hits=e.search("JAVA",false,10);
            check("case-insensitive search and TF ranking",hits.size()==3 && hits.get(0).path().equals(Path.of("a.txt")));
            check("AND query",e.search("java cloud",true,10).size()==2);
            check("OR query",e.search("java cloud",false,10).size()==4);
            check("unknown term AND",e.search("java nonexistent",true,10).isEmpty());
            check("unknown term OR",e.search("java nonexistent",false,10).size()==3);
            check("empty query",e.search("  !!!",false,10).isEmpty());
            check("unicode search",e.search("CAFÉ",false,10).size()==1);
            check("top-K heap",e.search("java",false,1).equals(hits.subList(0,1)));
            check("duplicate query words ignored",e.search("java java",false,10).equals(hits));
            check("prefix trie",e.suggest("TH",10).equals(List.of("threading")));
            check("missing prefix",e.suggest("zz",10).isEmpty());
            check("tie broken by path",hits.get(1).path().equals(Path.of("b.md")));
            e.build(root,1);
            check("one vs four threads same ranking",e.search("java",false,10).equals(hits));
            var pool=Executors.newFixedThreadPool(4);
            try { var jobs=new ArrayList<Callable<Boolean>>(); for(int i=0;i<50;i++) jobs.add(()->e.search("java",false,10).equals(hits));
                boolean ok=true; for(var f:pool.invokeAll(jobs)) ok &= f.get(); check("50 concurrent searches",ok);
            } finally { pool.shutdownNow(); }
            Files.writeString(root.resolve("a.txt"),"replaced"); e.build(root,2);
            check("refresh removes stale terms",e.search("café",false,10).isEmpty());
            boolean invalid=false; try { e.build(root.resolve("missing"),2); } catch(java.io.IOException ex) {invalid=true;}
            check("invalid directory preserves prior index",invalid && e.search("replaced",false,10).size()==1);
            Path empty=Files.createDirectory(root.resolve("empty")); e.build(empty,2);
            check("empty directory",e.stats().orElseThrow().indexed()==0 && e.search("java",false,10).isEmpty());
            // Synthetic corpus: verify several thousand documents, not a production benchmark.
            Path big=Files.createDirectory(root.resolve("synthetic"));
            for(int i=0;i<3000;i++) Files.writeString(big.resolve(String.format(Locale.ROOT,"doc-%04d.txt",i)), "java search indexing token"+i+(i%100==0?" rarekeyword":""),StandardCharsets.UTF_8);
            var b=e.build(big,4);
            check("3000-file synthetic index",b.indexed()==3000 && e.search("rarekeyword",false,100).size()==30);
            System.out.printf(Locale.ROOT,"Synthetic run: %,d files, %,d terms, %,d postings, %d ms, %d workers%n",b.indexed(),b.terms(),b.postings(),b.millis(),b.workers());
            System.out.println("ALL TESTS PASSED: "+passed);
        } finally { try(var paths=Files.walk(root)) { for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } }
    }
}
