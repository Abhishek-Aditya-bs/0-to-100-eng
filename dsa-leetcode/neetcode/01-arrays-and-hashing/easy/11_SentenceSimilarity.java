/*
Problem 11: Sentence Similarity  [Arrays & Hashing | Easy]
LeetCode: 734 - https://leetcode.com/problems/sentence-similarity/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A sentence is given as an array of words. Given two sentences sentence1 and sentence2
(each a String[]), and a list of similar word pairs similarPairs where each pair
[xi, yi] declares xi and yi similar, return true iff the two sentences are similar.
Two sentences are similar when (a) they have the SAME number of words, and (b) for
every index i, sentence1[i] and sentence2[i] are similar. A word is always similar to
itself. Similarity is SYMMETRIC but NOT transitive (great~fine and fine~good does not
imply great~good).

Constraints:
- words length up to 1000; pairs length up to 2000; each word length up to 20.

Example:
  Input:  sentence1 = ["great","acting","skills"]
          sentence2 = ["fine","drama","talent"]
          similarPairs = [["great","fine"],["drama","acting"],["skills","talent"]]
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First reject immediately if the two sentences differ in length. Then, for each index,
compare the pair of words: if they are equal they're fine; otherwise scan the entire
similarPairs list looking for a pair matching them in either order. Scanning all pairs
for every word position costs O(n * p) where n is sentence length and p is the number
of pairs, plus string-comparison cost, which is slow when both are large.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the relation is not transitive, this is a direct lookup problem, not union-find.
I build a HashSet of all similar pairs (stored as a "word1#word2" key, inserting both
orderings, or storing a canonical concatenation and checking both). Then I walk both
sentences in lockstep: equal words pass; otherwise I check the set in O(1). One failure
means not similar. Total O(n + p) time after an O(p) preprocessing pass.
*/

import java.util.HashSet;
import java.util.List;
import java.util.Arrays;

class SentenceSimilarity {
    public boolean areSentencesSimilar(String[] sentence1, String[] sentence2,
                                       List<List<String>> similarPairs) {
        // Different word counts can never be similar.
        if (sentence1.length != sentence2.length) return false;

        // Store each similar pair as a single string key. Inserting both orderings
        // lets us check symmetry with one O(1) lookup later.
        HashSet<String> pairs = new HashSet<>();
        for (List<String> p : similarPairs) {
            pairs.add(p.get(0) + "#" + p.get(1));
            pairs.add(p.get(1) + "#" + p.get(0));
        }

        for (int i = 0; i < sentence1.length; i++) {
            String a = sentence1[i], b = sentence2[i];
            if (a.equals(b)) continue;              // a word is always similar to itself
            // Not equal: must be an explicit similar pair (either ordering works).
            if (!pairs.contains(a + "#" + b)) return false;
        }
        return true; // every position passed
    }

    public static void main(String[] args) {
        SentenceSimilarity sol = new SentenceSimilarity();
        String[] s1 = {"great", "acting", "skills"};
        String[] s2 = {"fine", "drama", "talent"};
        List<List<String>> pairs = Arrays.asList(
            Arrays.asList("great", "fine"),
            Arrays.asList("drama", "acting"),
            Arrays.asList("skills", "talent"));
        System.out.println(sol.areSentencesSimilar(s1, s2, pairs)); // true

        // Different lengths -> false
        System.out.println(sol.areSentencesSimilar(
            new String[]{"great"}, new String[]{"doubleplus", "good"},
            Arrays.asList())); // false
    }
}

/* COMPLEXITY: Time O(n + p), Space O(p).  TIPS/GOTCHAS: Relation is NOT transitive
   (so no union-find here) but IS symmetric, and every word is similar to itself. */
