/*
Problem 03: Count Prefix and Suffix Pairs II  [Tries | Hard]
LeetCode: 3045 - https://leetcode.com/problems/count-prefix-and-suffix-pairs-ii/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string array 'words'. Define isPrefixAndSuffix(s1, s2)
to be true iff s1 is BOTH a prefix AND a suffix of s2. Return the number of
index pairs (i, j) with i < j such that isPrefixAndSuffix(words[i], words[j])
is true.

Constraints:
  - 1 <= words.length <= 10^5
  - 1 <= words[i].length <= 10^5
  - words[i] consists only of lowercase English letters.
  - Sum of all word lengths <= 5 * 10^5.

Example:
  Input:  words = ["a","aba","ababa","aa"]
  Output: 4
  Valid pairs: (0,1) "a" in "aba", (0,2) "a" in "ababa", (0,3) "a" in "aa",
               (1,2) "aba" in "ababa".

--- BRUTE FORCE (approach only, NO code) ---
For every pair (i, j) with i < j, check whether words[i] is both a prefix and a
suffix of words[j] via direct string startsWith/endsWith. That is O(n^2)
pairs, each costing up to O(L) for the comparison, giving O(n^2 * L). With
n up to 10^5 this is ~10^10+ and times out badly. The redundancy is that many
words share the same prefix/suffix structure but are compared independently.

--- OPTIMAL (how I'd explain it in an interview) ---
Encode each word as a sequence of CHARACTER PAIRS: the i-th pair is
(word[i], word[len-1-i]) — the i-th char from the front zipped with the i-th
char from the back. If words[i] is both a prefix and suffix of words[j], then
words[i]'s pair sequence is exactly a PREFIX of words[j]'s pair sequence (and
same length means equal). So we build a Trie keyed on these (front,back) pairs.
For each word j, walk its pair-path through the Trie summing the count stored at
each node already-inserted words ended on (those are exactly the earlier words
whose full pair-sequence is a prefix of word j's) — then insert word j by
bumping a count on its terminal node. One pass, O(sum of lengths).
*/

import java.util.HashMap;
import java.util.Map;

class CountPrefixAndSuffixPairsII {

    // --- Hand-built Trie node keyed on (front,back) char pairs ---
    static class TrieNode {
        // child key = front*26 + back (a single int encoding the char pair)
        Map<Integer, TrieNode> children = new HashMap<>();
        int count = 0; // how many earlier words END exactly at this node
    }

    public long countPrefixSuffixPairs(String[] words) {
        TrieNode root = new TrieNode();
        long answer = 0;

        for (String w : words) {
            int len = w.length();
            TrieNode node = root;
            // Walk the pair-path; every terminal node we pass is an earlier word
            // that is a prefix+suffix of w, so add its count.
            for (int i = 0; i < len; i++) {
                int front = w.charAt(i) - 'a';
                int back = w.charAt(len - 1 - i) - 'a';
                int key = front * 26 + back; // encode the pair as one int
                TrieNode next = node.children.get(key);
                if (next == null) {
                    next = new TrieNode();
                    node.children.put(key, next);
                }
                node = next;
                answer += node.count; // earlier words ending exactly here match w
            }
            node.count++; // register w itself at its terminal node for future words
        }
        return answer;
    }

    public static void main(String[] args) {
        CountPrefixAndSuffixPairsII sol = new CountPrefixAndSuffixPairsII();
        System.out.println(sol.countPrefixSuffixPairs(new String[]{"a","aba","ababa","aa"})); // 4
        System.out.println(new CountPrefixAndSuffixPairsII()
                .countPrefixSuffixPairs(new String[]{"pa","papa","ma","mama"})); // 2
        System.out.println(new CountPrefixAndSuffixPairsII()
                .countPrefixSuffixPairs(new String[]{"abab","ab"})); // 0
    }
}

/* COMPLEXITY: Time O(sum of word lengths) — each char processed once;
   Space O(sum of word lengths) for the pair-Trie. TIPS/GOTCHAS: The (front,back)
   pair encoding is the whole trick — it makes "prefix AND suffix" equivalent to a
   single prefix match in the Trie. Use 'long' for the answer (can exceed int). */
