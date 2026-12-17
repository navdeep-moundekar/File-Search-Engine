package filesearch;

import java.util.*;

/** Sorted children give deterministic, alphabetical prefix suggestions. */
final class Trie {
    private static final class Node {
        final NavigableMap<Integer, Node> children = new TreeMap<>();
        boolean terminal;
    }
    private final Node root = new Node();
    void add(String word) {
        Node n = root;
        for (int cp : word.codePoints().toArray()) n = n.children.computeIfAbsent(cp, k -> new Node());
        n.terminal = true;
    }
    List<String> suggest(String prefix, int limit) {
        if (prefix.isEmpty() || limit <= 0) return List.of();
        Node n = root;
        for (int cp : prefix.codePoints().toArray()) {
            n = n.children.get(cp);
            if (n == null) return List.of();
        }
        // Iterative DFS avoids stack overflow on unusually long tokens.
        record Frame(Node node, Iterator<Map.Entry<Integer, Node>> children, int length) {}
        var stack = new ArrayDeque<Frame>();
        var path = new StringBuilder(prefix);
        var result = new ArrayList<String>();
        if (n.terminal) result.add(prefix);
        stack.push(new Frame(n, n.children.entrySet().iterator(), path.length()));
        while (!stack.isEmpty() && result.size() < limit) {
            Frame f = stack.peek();
            if (!f.children().hasNext()) { stack.pop(); continue; }
            var e = f.children().next();
            path.setLength(f.length());
            path.appendCodePoint(e.getKey());
            Node child = e.getValue();
            if (child.terminal) result.add(path.toString());
            stack.push(new Frame(child, child.children.entrySet().iterator(), path.length()));
        }
        return List.copyOf(result);
    }
}
