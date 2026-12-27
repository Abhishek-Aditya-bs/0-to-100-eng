/*
Problem 05: Merge Strings Alternately  [Two Pointers | Easy]
LeetCode: 1768 - https://leetcode.com/problems/merge-strings-alternately/

--- PROBLEM STATEMENT ---
You are given two strings word1 and word2. Merge the strings by adding letters in
alternating order, starting with word1. If a string is longer than the other, append the
additional letters onto the end of the merged string. Return the merged string.

Constraints:
  - 1 <= word1.length, word2.length <= 100
  - word1 and word2 consist of lowercase English letters.

Example:
  Input:  word1 = "abc", word2 = "pqr"
  Output: "apbqcr"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to figure out the shorter length, loop that many times appending one char
from each, then separately substring/append the remaining tail of the longer string. This
works in O(n + m) but the extra bookkeeping of slicing the leftover tail is clumsy and
easy to get wrong at the boundaries.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two indices i and j and one StringBuilder. Loop while either index is still in range:
at each step, if i is valid append word1[i] and advance i, then if j is valid append
word2[j] and advance j. The validity checks naturally handle the leftover tail of the
longer string with no special-casing. One linear pass, O(n + m).
*/

class MergeStringsAlternately {

    public String mergeAlternately(String word1, String word2) {
        StringBuilder sb = new StringBuilder();
        int i = 0, j = 0;
        // continue while either string has characters remaining
        while (i < word1.length() || j < word2.length()) {
            if (i < word1.length()) sb.append(word1.charAt(i++)); // take from word1 first
            if (j < word2.length()) sb.append(word2.charAt(j++)); // then from word2
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        MergeStringsAlternately sol = new MergeStringsAlternately();
        System.out.println(sol.mergeAlternately("abc", "pqr"));   // apbqcr
        System.out.println(sol.mergeAlternately("ab", "pqrs"));   // apbqrs
        System.out.println(sol.mergeAlternately("abcd", "pq"));   // apbqcd
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m) for the output.
   TIPS/GOTCHAS: Use OR (not AND) in the loop so the longer string's tail is appended automatically. */
