/*
Problem 02: Sum of Prefix Scores of Strings  [Tries | Hard]
LeetCode: 2416 - https://leetcode.com/problems/sum-of-prefix-scores-of-strings/

--- PROBLEM STATEMENT ---
You are given an array 'words' of size n of non-empty strings. The SCORE of a
string 'term' is the number of strings words[i] such that 'term' is a prefix of
words[i] (a string is a prefix of itself). Return an array 'answer' of size n
where answer[i] is the sum of scores of every non-empty prefix of words[i].

Constraints:
  - 1 <= words.length <= 1000
  - 1 <= words[i].length <= 1000
  - words[i] consists of lowercase English letters.

Example:
  Input:  words = ["abc","ab","bc","b"]
  Output: [5,4,3,2]
  "abc" -> prefixes "a"(2) + "ab"(2) + "abc"(1) = 5
  "ab"  -> "a"(2) + "ab"(2) = 4
  "bc"  -> "b"(2) + "bc"(1) = 3
  "b"   -> "b"(2) = 2

--- BRUTE FORCE (approach only, NO code) ---
For each word, generate all its prefixes; for each prefix, scan every word in
the array to count how many have that prefix, then sum. That is roughly
O(n^2 * L^2) (n words, up to L prefixes each, and an O(L) prefix check against
every other word). With n and L up to 1000 this is ~10^12 operations and
hopelessly slow. The wasted work is re-counting identical prefixes that many
words share.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a Trie and, while INSERTING each word, increment a 'count' on every node
along the path. After all insertions, count at a node equals exactly how many
words pass through it, i.e. the score of the prefix that node represents. Then
for each word, walk its path again and sum the counts of the nodes visited;
that sum is the answer for that word. Two linear passes over the total
characters: O(sum of word lengths). This converts the quadratic prefix-counting
into a single shared structure where each prefix is counted once.
*/

class SumOfPrefixScoresOfStrings {

    // --- Hand-built Trie node ---
    static class TrieNode {
        TrieNode[] children = new TrieNode[26];
        int count = 0; // how many inserted words pass through this node (= prefix score)
    }

    public int[] sumPrefixScores(String[] words) {
        TrieNode root = new TrieNode();

        // Pass 1: insert every word, bumping count on each node along the path.
        for (String w : words) {
            TrieNode node = root;
            for (int i = 0; i < w.length(); i++) {
                int idx = w.charAt(i) - 'a';
                if (node.children[idx] == null) node.children[idx] = new TrieNode();
                node = node.children[idx];
                node.count++; // this prefix occurs in one more word
            }
        }

        // Pass 2: for each word, sum the counts of all nodes on its path.
        int[] answer = new int[words.length];
        for (int k = 0; k < words.length; k++) {
            TrieNode node = root;
            int sum = 0;
            for (int i = 0; i < words[k].length(); i++) {
                node = node.children[words[k].charAt(i) - 'a'];
                sum += node.count; // score of this prefix
            }
            answer[k] = sum;
        }
        return answer;
    }

    public static void main(String[] args) {
        SumOfPrefixScoresOfStrings sol = new SumOfPrefixScoresOfStrings();
        int[] r1 = sol.sumPrefixScores(new String[]{"abc","ab","bc","b"});
        System.out.print("["); for (int i = 0; i < r1.length; i++) System.out.print(r1[i] + (i+1<r1.length?",":"")); System.out.println("]"); // [5,4,3,2]

        int[] r2 = sol.sumPrefixScores(new String[]{"abcd"});
        System.out.println(r2[0]); // 4
    }
}

/* COMPLEXITY: Time O(sum of word lengths) for both passes; Space O(sum of word
   lengths) for the Trie. TIPS/GOTCHAS: Increment count DURING insertion on every
   node (not just terminals) so each node's count is the prefix's score directly. */
