/*
Problem 01: Append Characters to String to Make Subsequence  [Arrays & Hashing | Medium]
LeetCode: 2486 - https://leetcode.com/problems/append-characters-to-string-to-make-subsequence/

--- PROBLEM STATEMENT ---
You are given two strings s and t consisting of only lowercase English letters.
Return the minimum number of characters that need to be appended to the END of s
so that t becomes a subsequence of s. A subsequence keeps relative order but may
skip characters.

Constraints: 1 <= s.length, t.length <= 1e5; lowercase English letters only.

Example:
  Input:  s = "coaching", t = "coding"
  Output: 4
  Explanation: Append "ding" -> s = "coachingding"; t is now a subsequence.
               We can match c,o,(skip a,c,h),i,(skip n,g)... matching "co" + "ing"
               needs the leftover "d..." appended. 4 chars must be appended.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to try every possible number of appended characters k from 0 upward,
build s + (last k chars of t) and test whether t is a subsequence. Each subsequence
test is O(n) and we might try up to len(t) values of k, giving roughly O(n*m). That
re-scans the same matched prefix repeatedly and is wasteful since the matching itself
already tells us exactly how far into t we got.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: a single greedy left-to-right scan finds the longest prefix of t that
is already a subsequence of s. Walk a pointer j over t; for each char of s, if it equals
t[j], advance j. Whatever part of t we never matched (len(t) - j) is exactly what must be
appended, because those remaining chars can simply be tacked onto the end in order. One
pass, O(n+m) time.
*/

class AppendCharactersToStringToMakeSubsequence {

    static int appendCharacters(String s, String t) {
        int j = 0;                       // pointer into t (how much of t is matched)
        int m = t.length();
        // Greedily match t against s in order.
        for (int i = 0; i < s.length() && j < m; i++) {
            if (s.charAt(i) == t.charAt(j)) {
                j++;                     // matched one more char of t
            }
        }
        // Unmatched suffix of t must be appended.
        return m - j;
    }

    public static void main(String[] args) {
        System.out.println(appendCharacters("coaching", "coding")); // 4
        System.out.println(appendCharacters("abcde", "a"));         // 0
        System.out.println(appendCharacters("z", "abcde"));         // 5
    }
}

/* COMPLEXITY: Time O(n+m), Space O(1).
   TIPS/GOTCHAS: Greedy first-match is optimal here; only the trailing unmatched part of t
   needs appending, so no DP/binary search is required. */
