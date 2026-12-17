package filesearch;

import java.util.*;
import java.util.regex.*;

/** Unicode-aware case-insensitive word tokenization. */
final class Tokenizer {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M}_]*");
    static List<String> words(String text) {
        var result = new ArrayList<String>();
        Matcher m = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) result.add(m.group());
        return result;
    }
    static Map<String, Integer> frequencies(String text) {
        Map<String, Integer> counts = new HashMap<>();
        Matcher m = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) counts.merge(m.group(), 1, Integer::sum);
        return counts;
    }
}
