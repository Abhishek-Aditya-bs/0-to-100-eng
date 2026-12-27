/*
Problem 55: Sentence Similarity II  [Graphs | Medium]
LeetCode: 737 - https://leetcode.com/problems/sentence-similarity-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A sentence is an array of words. Given two sentences sentence1 and sentence2 (each a String[])
and a list of similar pairs similarPairs where similarPairs[i] = [xi, yi] means word xi is
similar to word yi, return true if sentence1 and sentence2 are similar.
Similarity rules:
  - A word is similar to itself.
  - Similarity is SYMMETRIC: (a,b) similar => (b,a) similar.
  - Similarity is TRANSITIVE: if (a,b) and (b,c) are similar then (a,c) are similar.
Two sentences are similar only if they have the SAME number of words and each aligned pair
of words is similar.

Constraints:
  1 <= sentence1.length, sentence2.length <= 1000
  1 <= similarPairs.length <= 2000; each pair has length 2.
  1 <= word/pair-string length <= 20.

Example:
  sentence1 = ["great","acting","skills"], sentence2 = ["fine","drama","talent"],
  similarPairs = [["great","good"],["fine","good"],["acting","drama"],["skills","talent"]]
  Output: true   (great~good~fine, acting~drama, skills~talent)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build an adjacency-list graph from the pairs, then for each aligned word position run a
DFS/BFS from word1[i] to test if word2[i] is reachable. That works but repeats traversals:
each of up to n positions may explore the whole graph, giving roughly O(n * (V + E)) time.
With many positions and a large pair graph this is wasteful since connectivity is static.

--- OPTIMAL (how I'd explain it in an interview) ---
Transitive + symmetric similarity = connected components, which Union-Find models perfectly.
Union every similar pair so each connected group of words shares one root. Then for each
aligned position, two words are similar iff they are equal OR share the same root (constant
time after path compression / union by rank). First reject if lengths differ. Total work is
O(n + p * alpha) where alpha is the near-constant inverse Ackermann function.
*/

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Arrays;

class SentenceSimilarityII {

    // Union-Find over word strings (lazily registers words as it sees them)
    private final Map<String, String> parent = new HashMap<>();

    private String find(String x) {
        parent.putIfAbsent(x, x);            // a word is in its own set by default
        if (!parent.get(x).equals(x)) {
            parent.put(x, find(parent.get(x))); // path compression
        }
        return parent.get(x);
    }

    private void union(String a, String b) {
        parent.put(find(a), find(b));        // merge the two roots
    }

    public boolean areSentencesSimilarTwo(String[] sentence1, String[] sentence2,
                                          List<List<String>> similarPairs) {
        // Sentences of different lengths can never be similar
        if (sentence1.length != sentence2.length) return false;

        // Union all similar pairs to form connected components
        for (List<String> p : similarPairs) {
            union(p.get(0), p.get(1));
        }

        // Each aligned position must be equal or in the same component
        for (int i = 0; i < sentence1.length; i++) {
            String w1 = sentence1[i], w2 = sentence2[i];
            if (w1.equals(w2)) continue;                 // a word is similar to itself
            if (!find(w1).equals(find(w2))) return false; // different components -> not similar
        }
        return true;
    }

    public static void main(String[] args) {
        SentenceSimilarityII sol = new SentenceSimilarityII();

        String[] s1 = {"great", "acting", "skills"};
        String[] s2 = {"fine", "drama", "talent"};
        List<List<String>> pairs = Arrays.asList(
            Arrays.asList("great", "good"),
            Arrays.asList("fine", "good"),
            Arrays.asList("acting", "drama"),
            Arrays.asList("skills", "talent")
        );
        System.out.println(sol.areSentencesSimilarTwo(s1, s2, pairs)); // true

        // Different lengths -> false
        SentenceSimilarityII sol2 = new SentenceSimilarityII();
        System.out.println(sol2.areSentencesSimilarTwo(
            new String[]{"great"}, new String[]{"doubleplus", "good"},
            Arrays.asList())); // false
    }
}

/* COMPLEXITY: Time O(n + p * alpha(p)) (n = sentence length, p = #pairs; alpha ~ constant),
   Space O(p) for the parent map.
   TIPS/GOTCHAS: Check equal lengths FIRST. Remember a word is similar to itself even with no pairs.
   Note: "Sentence Similarity I" (734) is NON-transitive - there a simple pair set suffices, no Union-Find. */
