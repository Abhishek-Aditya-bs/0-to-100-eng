/*
Problem 11: Palindrome Partitioning  [Backtracking | Medium]
LeetCode: 131 - https://leetcode.com/problems/palindrome-partitioning/

--- PROBLEM STATEMENT ---
Given a string s, partition s such that every substring of the partition is a
palindrome. Return all possible palindrome partitionings of s.

Constraints:
- 1 <= s.length <= 16
- s consists of lowercase English letters only.

Example:
  Input:  s = "aab"
  Output: [["a","a","b"], ["aa","b"]]
  Explanation: Both partitions consist only of palindromic substrings.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to generate every possible way to cut the string into
contiguous pieces (there are 2^(n-1) cut placements between characters), then
for each full partition check that all pieces are palindromes and keep the valid
ones. Generating all cut combinations is 2^(n-1), and checking palindromes costs
O(n) per piece, giving roughly O(n * 2^n) time. This wastes work because it
builds entire partitions before discovering an early piece is not a palindrome.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking with pruning. Walk a "start" index over the string; for each
start, try every "end" cut and only recurse into the remainder if the substring
[start, end] is itself a palindrome. This prunes invalid branches the moment a
non-palindrome prefix appears, instead of building full partitions first. When
start reaches the end of the string, the current path is a complete valid
partition, so snapshot it into the result. The palindrome check is a simple
two-pointer scan.
*/

import java.util.ArrayList;
import java.util.List;

class PalindromePartitioning {

    public List<List<String>> partition(String s) {
        List<List<String>> result = new ArrayList<>();
        backtrack(s, 0, new ArrayList<>(), result);
        return result;
    }

    private void backtrack(String s, int start, List<String> path, List<List<String>> result) {
        // Base case: consumed the whole string -> current path is one valid partition
        if (start == s.length()) {
            result.add(new ArrayList<>(path)); // snapshot (copy) so later mutations don't corrupt it
            return;
        }
        // Try every cut: substring s[start..end] is the next piece
        for (int end = start; end < s.length(); end++) {
            // Prune: only proceed if this prefix piece is a palindrome
            if (isPalindrome(s, start, end)) {
                path.add(s.substring(start, end + 1)); // choose
                backtrack(s, end + 1, path, result);   // explore the remainder
                path.remove(path.size() - 1);          // un-choose (backtrack)
            }
        }
    }

    private boolean isPalindrome(String s, int lo, int hi) {
        while (lo < hi) {
            if (s.charAt(lo++) != s.charAt(hi--)) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        PalindromePartitioning sol = new PalindromePartitioning();
        System.out.println("aab -> " + sol.partition("aab")); // [[a, a, b], [aa, b]]
        System.out.println("a   -> " + sol.partition("a"));   // [[a]]
    }
}

/* COMPLEXITY: Time O(n * 2^n) worst case (2^n partitions, O(n) to copy each), Space O(n) recursion depth + output.
   TIPS/GOTCHAS: Always copy the path on success (new ArrayList<>(path)); the palindrome prune is what keeps it tractable. */
