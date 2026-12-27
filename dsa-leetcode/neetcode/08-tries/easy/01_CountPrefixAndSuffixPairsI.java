/*
Problem 01: Count Prefix and Suffix Pairs I  [Tries | Easy]
LeetCode: 3042 - https://leetcode.com/problems/count-prefix-and-suffix-pairs-i/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string array `words`.
Define isPrefixAndSuffix(str1, str2) = true iff str1 is BOTH a prefix AND a
suffix of str2.
  e.g. isPrefixAndSuffix("aba","ababa") = true  (prefix "aba..." and suffix "...aba")
       isPrefixAndSuffix("abc","abcd")  = false (prefix yes, suffix no)
Return the number of index pairs (i, j) with i < j such that
isPrefixAndSuffix(words[i], words[j]) is true.

Constraints:
  - 1 <= words.length <= 50
  - 1 <= words[i].length <= 10
  - words[i] consists of lowercase English letters.

Worked example:
  Input:  words = ["a","aba","ababa","aa"]
  Output: 4
  Pairs: (0,1) "a" in "aba"; (0,2) "a" in "ababa"; (0,3) "a" in "aa";
         (1,2) "aba" in "ababa".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every ordered pair (i, j) with i < j, check whether words[i] is both a
prefix and a suffix of words[j] using String.startsWith and String.endsWith.
Each check costs O(m) where m is the max word length, and there are O(n^2)
pairs, so the total is O(n^2 * m). With n <= 50 and m <= 10 this is trivially
fast, but it does not exploit any shared structure between words.

--- OPTIMAL (how I'd explain it in an interview) ---
The "Trie" idea: str1 is a prefix-and-suffix of str2 exactly when the sequence
of character PAIRS (str1[k], str1[k]) is a prefix of the sequence of pairs
(str2[k], str2[reverseIndex]). So for each word, walk a Trie keyed on the pair
(front-char, back-char) advancing simultaneously from both ends. Inserting
word[j] while counting how many already-inserted words[i] sit along the path of
matching pairs gives the answer in O(n * m) over the alphabet of 26x26 pairs.
The key insight is encoding prefix-and-suffix as a single combined prefix in a
Trie of character pairs.
*/

import java.util.HashMap;
import java.util.Map;

class CountPrefixAndSuffixPairsI {

    // Trie node keyed by a (frontChar, backChar) pair encoded as front*26+back.
    static class TrieNode {
        Map<Integer, TrieNode> children = new HashMap<>(); // pair-key -> child
        int count = 0; // how many inserted words END exactly at this node
    }

    public int countPrefixSuffixPairs(String[] words) {
        TrieNode root = new TrieNode();
        long ans = 0;

        for (String w : words) {
            TrieNode cur = root;
            int n = w.length();
            // Walk simultaneously from front (i) and back (n-1-i).
            for (int i = 0; i < n; i++) {
                int front = w.charAt(i) - 'a';
                int back = w.charAt(n - 1 - i) - 'a';
                int key = front * 26 + back; // unique id for the pair
                // Descend, creating the child path if missing.
                cur = cur.children.computeIfAbsent(key, k -> new TrieNode());
                // Every previously-inserted word that ENDED at this node is a
                // word that is both prefix and suffix of the current word w.
                ans += cur.count;
            }
            // Mark that one more word ends exactly here (the full word w).
            cur.count++;
        }
        return (int) ans;
    }

    public static void main(String[] args) {
        CountPrefixAndSuffixPairsI sol = new CountPrefixAndSuffixPairsI();

        String[] a = {"a", "aba", "ababa", "aa"};
        System.out.println(sol.countPrefixSuffixPairs(a)); // expected 4

        String[] b = {"pa", "papa", "ma", "mama"};
        System.out.println(sol.countPrefixSuffixPairs(b)); // expected 2
    }
}

/* COMPLEXITY: Time O(n * m) over a 26*26 pair-alphabet (n words, m = max length),
   Space O(total chars) for the Trie. Brute force is O(n^2 * m) and fine here too.
   TIPS/GOTCHAS: A word equals one of its own only across distinct indices i<j —
   we count each word against EARLIER inserts (cur.count is read BEFORE the final
   count++), so a word is never paired with itself. Encode the char pair as a
   single int key so each Trie edge represents matching front+back chars at once. */
