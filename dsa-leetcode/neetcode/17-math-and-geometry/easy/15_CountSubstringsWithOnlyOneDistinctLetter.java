/*
Problem 15: Count Substrings with Only One Distinct Letter  [Math & Geometry | Easy]
LeetCode: 1180 - https://leetcode.com/problems/count-substrings-with-only-one-distinct-letter/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s, return the number of substrings that have only ONE distinct
letter (i.e. substrings made of a single repeated character).
Constraints: 1 <= s.length <= 1000, s consists of only lowercase English letters.

Example:
  Input: s = "aaaba" -> Output: 8
  The qualifying substrings are: "aaa" (1), "aa" (2), "a" (4 single a's including
  the one after b), "b" (1). 1 + 2 + 4 + 1 = 8.
  (Run "aaa" of length 3 contributes 3*4/2 = 6, "b" contributes 1, "a" contributes 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every substring with two nested pointers, and for each substring check
whether all its characters are identical, incrementing a counter when they are.
There are O(n^2) substrings and verifying each is up to O(n), so this is O(n^3)
time (or O(n^2) if you extend each window incrementally) and O(1) space. It is
far more work than necessary because it ignores the structure of consecutive runs.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a substring of one distinct letter must lie entirely
within a maximal RUN of identical characters. A run of length L contains exactly
L*(L+1)/2 such substrings (choose any start and end inside it). So we scan the
string once, measure the length of each consecutive run, and add L*(L+1)/2 for
each run. This is a single O(n) pass with O(1) extra space.
*/

class CountSubstringsWithOnlyOneDistinctLetter {

    public int countLetters(String s) {
        long count = 0;          // total substrings (long for safety)
        int n = s.length();
        int i = 0;
        while (i < n) {
            int j = i;
            // Extend j over the maximal run of the same character as s[i].
            while (j < n && s.charAt(j) == s.charAt(i)) j++;
            long len = j - i;            // length L of this run
            count += len * (len + 1) / 2; // L*(L+1)/2 substrings from this run
            i = j;                        // jump to the start of the next run
        }
        return (int) count;
    }

    public static void main(String[] args) {
        CountSubstringsWithOnlyOneDistinctLetter sol = new CountSubstringsWithOnlyOneDistinctLetter();
        System.out.println("\"aaaba\" -> " + sol.countLetters("aaaba")); // 8
        System.out.println("\"aaaaaaaaaa\" -> " + sol.countLetters("aaaaaaaaaa")); // 55
        System.out.println("\"abc\" -> " + sol.countLetters("abc")); // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Sum L*(L+1)/2 per run, not per character. Use long for the formula to avoid overflow on long runs. */
