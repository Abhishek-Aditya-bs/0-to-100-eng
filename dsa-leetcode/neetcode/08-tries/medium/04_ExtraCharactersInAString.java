/*
Problem 04: Extra Characters in a String  [Tries | Medium]
LeetCode: 2707 - https://leetcode.com/problems/extra-characters-in-a-string/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string s and a dictionary of words. You have to break s into one or
more non-overlapping substrings such that each substring is present in the dictionary. There may
be some EXTRA characters in s which are not part of any substring. Return the minimum number of
extra characters left over if you break up s optimally.

Constraints:
  - 1 <= s.length <= 50
  - 1 <= dictionary.length <= 50
  - 1 <= dictionary[i].length <= 50
  - dictionary[i] and s consist of only lowercase English letters.
  - dictionary contains distinct words.

Worked example:
  Input:  s = "leetscode", dictionary = ["leet","code","leetcode"]
  Output: 1
  Explanation: Break s into "leet" (0..3) and "code" (5..8). Index 4 ('s') is the single extra
  character, so the answer is 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every way to break s: at each index either treat the current char as extra, or match any
dictionary word that starts here and jump past it. Explore all such choices recursively and take
the minimum extras. Without memoization the recursion branches exponentially (roughly O(2^n) over
break points, times the cost of word matching), which is fine for n=50 only if memoized but
explosive otherwise.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a trie from the dictionary, then DP over suffixes. Let dp[i] = minimum extra characters in
s[i:]. Base case dp[n] = 0. From index i we either (a) mark s[i] as extra: 1 + dp[i+1], or
(b) walk the trie from i; whenever we hit an end-of-word at index j we can take s[i..j] for free
and use dp[j+1]. Take the minimum over all options. The trie lets us enumerate every dictionary
word starting at i in O(remaining length) by a single forward walk instead of re-testing each
dictionary word. Overall O(n^2) time with the trie walk.
*/

class ExtraCharactersInAString {

    // Hand-rolled trie node: 26 lowercase children + end-of-word flag.
    static class TrieNode {
        TrieNode[] children = new TrieNode[26];
        boolean isEnd = false;
    }

    private TrieNode buildTrie(String[] dictionary) {
        TrieNode root = new TrieNode();
        for (String w : dictionary) {
            TrieNode cur = root;
            for (int k = 0; k < w.length(); k++) {
                int idx = w.charAt(k) - 'a';
                if (cur.children[idx] == null) cur.children[idx] = new TrieNode();
                cur = cur.children[idx];
            }
            cur.isEnd = true; // mark complete dictionary word
        }
        return root;
    }

    public int minExtraChar(String s, String[] dictionary) {
        int n = s.length();
        TrieNode root = buildTrie(dictionary);

        // dp[i] = min extra chars to cover suffix s[i..n-1]. dp[n] = 0 (empty suffix).
        int[] dp = new int[n + 1];
        dp[n] = 0;

        // Fill right-to-left so dp[j+1] / dp[i+1] are already known.
        for (int i = n - 1; i >= 0; i--) {
            // Option (a): treat s[i] as an extra character.
            dp[i] = dp[i + 1] + 1;

            // Option (b): walk the trie from i; every end-of-word at j means s[i..j] is free.
            TrieNode cur = root;
            for (int j = i; j < n; j++) {
                int idx = s.charAt(j) - 'a';
                if (cur.children[idx] == null) break; // no dictionary word continues this path
                cur = cur.children[idx];
                if (cur.isEnd) {
                    // s[i..j] is a dictionary word: those chars cost nothing, recurse on s[j+1:].
                    dp[i] = Math.min(dp[i], dp[j + 1]);
                }
            }
        }
        return dp[0];
    }

    public static void main(String[] args) {
        ExtraCharactersInAString s = new ExtraCharactersInAString();

        System.out.println(s.minExtraChar("leetscode",
                new String[]{"leet", "code", "leetcode"})); // 1

        System.out.println(s.minExtraChar("sayhelloworld",
                new String[]{"hello", "world"}));           // 3  (s,a,y are extra)
    }
}

/* COMPLEXITY: Time O(n^2) (each start index walks at most n chars in the trie),
   Space O(n + total dict chars). TIPS/GOTCHAS: DP is over SUFFIXES with dp[n]=0; only count
   end-of-word nodes as valid word boundaries, and always keep the "skip char as extra" option. */
