/*
Problem 02: Counting Words With a Given Prefix  [Tries | Easy]
LeetCode: 2185 - https://leetcode.com/problems/counting-words-with-a-given-prefix/

--- PROBLEM STATEMENT ---
You are given an array of strings `words` and a string `pref`.
Return the number of strings in `words` that contain `pref` as a PREFIX.
A prefix of a string s is any leading contiguous substring of s.

Constraints:
  - 1 <= words.length <= 100
  - 1 <= words[i].length, pref.length <= 100
  - words[i] and pref consist of lowercase English letters.

Worked example:
  Input:  words = ["pay","attention","practice","attend"], pref = "at"
  Output: 2
  ("attention" and "attend" start with "at")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Iterate over each word and call word.startsWith(pref), incrementing a counter on
each match. Each startsWith comparison is O(p) where p = pref.length, so the
total is O(n * p). With n,p <= 100 this is the simplest correct solution and is
already optimal for a single query; there is nothing to amortize across just one
prefix lookup.

--- OPTIMAL (how I'd explain it in an interview) ---
The Trie shines when you must answer MANY prefix-count queries over the same
word set. Insert every word into a Trie, storing at each node a `passCount` of
how many inserted words pass THROUGH that node. To answer a query, walk the Trie
following pref's characters; the passCount at the node where pref ends is the
number of words having pref as a prefix (in O(p)). Build is O(total chars); each
query is O(p) regardless of n. Below I build the Trie and answer the single
required query through it to demonstrate the structure.
*/

class CountingWordsWithAGivenPrefix {

    // Trie node with 26-way children and a counter of words passing through it.
    static class TrieNode {
        TrieNode[] children = new TrieNode[26];
        int passCount = 0; // # of inserted words that go through this node
    }

    private final TrieNode root = new TrieNode();

    // Insert a word, bumping passCount on every node along its path.
    private void insert(String word) {
        TrieNode cur = root;
        for (int i = 0; i < word.length(); i++) {
            int c = word.charAt(i) - 'a';
            if (cur.children[c] == null) cur.children[c] = new TrieNode();
            cur = cur.children[c];
            cur.passCount++; // this word passes through here
        }
    }

    // Count words having `pref` as a prefix: walk to pref's end node, read count.
    private int countWithPrefix(String pref) {
        TrieNode cur = root;
        for (int i = 0; i < pref.length(); i++) {
            int c = pref.charAt(i) - 'a';
            if (cur.children[c] == null) return 0; // no word reaches this far
            cur = cur.children[c];
        }
        return cur.passCount; // words passing through pref's terminal node
    }

    public int prefixCount(String[] words, String pref) {
        for (String w : words) insert(w); // build Trie from the word set
        return countWithPrefix(pref);      // answer the prefix query in O(p)
    }

    public static void main(String[] args) {
        String[] a = {"pay", "attention", "practice", "attend"};
        System.out.println(new CountingWordsWithAGivenPrefix().prefixCount(a, "at")); // 2

        String[] b = {"leetcode", "win", "loops", "success"};
        System.out.println(new CountingWordsWithAGivenPrefix().prefixCount(b, "code")); // 0
    }
}

/* COMPLEXITY: Build O(sum of word lengths), each prefix query O(p). Brute-force
   String.startsWith is O(n * p) and equally valid for one query.
   TIPS/GOTCHAS: passCount counts words THROUGH a node (not words ENDING there),
   which is exactly the prefix count. If pref runs off the Trie (null child),
   return 0 immediately. Use a fresh Trie per object/query set to avoid stale state. */
