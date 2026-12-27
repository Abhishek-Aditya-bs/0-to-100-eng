/*
Problem 83: Synonymous Sentences  [Arrays & Hashing | Medium]
LeetCode: 1258 - https://leetcode.com/problems/synonymous-sentences/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a list of equivalent string pairs `synonyms` (where synonyms[i] = [a, b] means a and b
are synonyms) and a sentence `text`. Generate all possible sentences by replacing each word with any
of its synonyms (synonymy is transitive: if a~b and b~c, then a~c). Return ALL generated sentences,
sorted lexicographically.
Constraints: 0 <= synonyms.length <= 10; words are lowercase letters; text has at most ~10 words;
a word not appearing in any synonym pair stays fixed.

Worked example:
  Input: synonyms = [["happy","joy"],["sad","sorrow"],["joy","cheerful"]],
         text = "I am happy today but was sad yesterday"
  Output (sorted):
    "I am cheerful today but was sad yesterday"
    "I am cheerful today but was sorrow yesterday"
    "I am happy today but was sad yesterday"
    "I am happy today but was sorrow yesterday"
    "I am joy today but was sad yesterday"
    "I am joy today but was sorrow yesterday"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First figure out synonym groups by treating each pair as a graph edge and finding connected
components via BFS/DFS. Then for each word in the sentence, look up its group (or just itself).
Naively, you could enumerate the Cartesian product of all word-choices using nested loops or
recursion without pre-sorting, then sort the final list. The challenge is just organizing the
grouping and the combinatorial expansion cleanly; complexity is exponential in the number of
replaceable words regardless.

--- OPTIMAL (how I'd explain it in an interview) ---
Build synonym groups with Union-Find (or BFS) over the pairs so each word maps to its representative,
and collect all members of each group sorted. Then do a backtracking/DFS over the words of the
sentence: for the current word, if it belongs to a group, branch on each synonym (iterate the group's
members in sorted order); otherwise keep the word as-is. Append completed sentences to the result.
Because we expand synonyms in sorted order and process words left to right, the output naturally comes
out lexicographically sorted (a final sort is a safe guarantee). Complexity is O(product of group sizes)
sentences, which is inherent to the problem.
*/

import java.util.*;

class SynonymousSentences {

    private Map<String, String> parent = new HashMap<>();

    private String find(String x) {
        parent.putIfAbsent(x, x);
        if (!parent.get(x).equals(x)) {
            parent.put(x, find(parent.get(x))); // path compression
        }
        return parent.get(x);
    }

    private void union(String a, String b) {
        parent.put(find(a), find(b)); // merge the two synonym groups
    }

    public List<String> generateSentences(List<List<String>> synonyms, String text) {
        // 1) Union all synonym pairs so equivalent words share a representative.
        for (List<String> pair : synonyms) {
            union(pair.get(0), pair.get(1));
        }

        // 2) Group every known word under its representative, keeping members sorted.
        Map<String, List<String>> groups = new HashMap<>();
        for (String w : parent.keySet()) {
            groups.computeIfAbsent(find(w), k -> new ArrayList<>()).add(w);
        }
        for (List<String> g : groups.values()) {
            Collections.sort(g); // sorted members => lexicographic expansion
        }

        // 3) Backtrack over the sentence, branching on synonyms of each word.
        String[] words = text.split(" ");
        List<String> result = new ArrayList<>();
        dfs(words, 0, new StringBuilder(), groups, result);

        Collections.sort(result); // guarantee full lexicographic order
        return result;
    }

    private void dfs(String[] words, int i, StringBuilder sb,
                     Map<String, List<String>> groups, List<String> result) {
        if (i == words.length) {
            result.add(sb.toString());
            return;
        }
        int len = sb.length();
        String word = words[i];
        // Candidate replacements: the word's synonym group, or just the word itself.
        List<String> options = groups.getOrDefault(find(word), Collections.singletonList(word));
        // If the word was never in any pair, find() created a singleton group {word} for it.
        for (String choice : options) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(choice);
            dfs(words, i + 1, sb, groups, result);
            sb.setLength(len); // backtrack to state before this word
        }
    }

    public static void main(String[] args) {
        SynonymousSentences sol = new SynonymousSentences();
        List<List<String>> synonyms = Arrays.asList(
            Arrays.asList("happy", "joy"),
            Arrays.asList("sad", "sorrow"),
            Arrays.asList("joy", "cheerful")
        );
        List<String> out = sol.generateSentences(synonyms, "I am happy today but was sad yesterday");
        out.forEach(System.out::println);
        // Expect 6 sentences in lexicographic order (cheerful/happy/joy x sad/sorrow).
    }
}

/* COMPLEXITY: Time O(P * L) where P = product of group sizes (number of sentences) and L = sentence length,
   plus O(W) union ops. Space O(P * L) for the output. TIPS/GOTCHAS: Synonymy is transitive -> use Union-Find,
   not just direct pairs. Sort each group's members so DFS emits results in lexicographic order; a word absent
   from all pairs must still be emitted unchanged (find() lazily creates a singleton group for it). */
