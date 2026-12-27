/*
Problem 18: Minimum Length of String after Deleting Similar Ends  [Two Pointers | Medium]
LeetCode: 1750 - https://leetcode.com/problems/minimum-length-of-string-after-deleting-similar-ends/

--- PROBLEM STATEMENT ---
Given a string s consisting only of characters 'a', 'b', and 'c', you may apply the following
operation ANY number of times (possibly zero):
  1. Pick a NON-EMPTY prefix of s where all its characters are equal.
  2. Pick a NON-EMPTY suffix of s where all its characters are equal.
  3. The prefix and suffix must NOT intersect at any index.
  4. The characters of the prefix and suffix must be the SAME.
  5. Delete both the prefix and the suffix.
Return the MINIMUM possible length of s after performing the operation any number of times.

Key constraints:
  - 1 <= s.length <= 10^5
  - s consists only of 'a', 'b', 'c'.

Example:
  Input:  s = "cabaabac"
  Output: 0
  Explanation: Remove 'c'/'c' -> "abaaba"; remove 'a'/'a' -> "baab"; remove 'b'/'b' -> "aa";
  remove 'a'/'a' -> "". Length 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to simulate: repeatedly find the matching equal-character prefix and suffix,
delete them by building a new (smaller) substring, and loop until no more deletions are possible.
Each deletion can rebuild an O(n) string and we may do O(n) deletions, giving O(n^2) time and
extra space for the rebuilt strings. We can avoid all the copying with index pointers.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: deletion only ever happens at the two ENDS, so I never need to materialize new
strings — I just shrink a window with two pointers lo and hi. While lo < hi and the characters
at lo and hi are equal, I record that character, then advance lo past ALL equal characters and
retreat hi past ALL equal characters (greedily eating each matching block from both sides). I
stop when the ends differ or the pointers cross. The remaining length is hi - lo + 1 (or 0 if
they crossed). O(n) time, O(1) space.
*/

class MinimumLengthOfStringAfterDeletingSimilarEnds {

    public int minimumLength(String s) {
        int lo = 0, hi = s.length() - 1;           // two pointers shrinking the window
        while (lo < hi && s.charAt(lo) == s.charAt(hi)) {
            char c = s.charAt(lo);                 // matching character on both ends
            // eat the whole equal-char prefix block (but don't pass hi)
            while (lo <= hi && s.charAt(lo) == c) lo++;
            // eat the whole equal-char suffix block (but don't pass lo)
            while (hi >= lo && s.charAt(hi) == c) hi--;
        }
        // remaining length; if pointers crossed, clamp to 0
        return Math.max(0, hi - lo + 1);
    }

    public static void main(String[] args) {
        MinimumLengthOfStringAfterDeletingSimilarEnds sol =
                new MinimumLengthOfStringAfterDeletingSimilarEnds();

        System.out.println(sol.minimumLength("ca"));         // 2
        System.out.println(sol.minimumLength("cabaabac"));   // 0
        System.out.println(sol.minimumLength("aabccabba"));  // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Inside each iteration keep the lo<=hi / hi>=lo guards so the two inner while
   loops don't overshoot past each other. Final answer = max(0, hi - lo + 1) to handle crossing. */
