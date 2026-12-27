/*
Problem 06: Check if One String Swap Can Make Strings Equal  [Greedy | Easy]
LeetCode: 1790 - https://leetcode.com/problems/check-if-one-string-swap-can-make-strings-equal/

--- PROBLEM STATEMENT ---
You are given two strings `s1` and `s2` of equal length. In one "string swap" you pick two
indices i and j (within ONE string) and swap the characters at those positions. Return true
if you can make s1 equal to s2 by performing AT MOST ONE such swap on exactly one of the two
strings (zero swaps allowed if they're already equal).
Constraints: 1 <= s1.length, s2.length <= 100, s1.length == s2.length, lowercase letters.
Example: Input s1 = "bank", s2 = "kanb" -> Output true (swap indices 0 and 3 in s2).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every pair of indices (i, j) in s1, perform that swap on a copy, and check whether the
result equals s2; also handle the no-swap case. That's O(n^2) swap attempts, each with an
O(n) equality check, for O(n^3) (or O(n^2) if you compare smartly). It correctly covers all
single swaps but is wasteful given how constrained a single swap is.

--- OPTIMAL (how I'd explain it in an interview) ---
Scan both strings together and collect the indices where they differ. If there are zero
differences the strings are already equal (return true). If there are exactly two
differing positions i and j, a single swap can fix them iff the mismatched characters are
crossed: s1[i] == s2[j] and s1[j] == s2[i]. Any other count of differences (1, or 3+) cannot
be repaired with a single swap, so return false. This is one linear pass, O(n) time, O(1)
space (we only ever need to remember up to two differing indices).
*/

class CheckIfOneStringSwapCanMakeStringsEqual {
    static boolean areAlmostEqual(String s1, String s2) {
        int first = -1, second = -1; // indices of the first two mismatches
        int diffs = 0;
        for (int i = 0; i < s1.length(); i++) {
            if (s1.charAt(i) != s2.charAt(i)) {
                diffs++;
                if (diffs == 1) first = i;
                else if (diffs == 2) second = i;
                else return false;       // more than two mismatches -> impossible
            }
        }
        if (diffs == 0) return true;     // already equal, zero swaps
        if (diffs != 2) return false;    // exactly one mismatch can't be fixed by a swap
        // exactly two mismatches: the swap works only if the chars are cross-matched
        return s1.charAt(first) == s2.charAt(second)
            && s1.charAt(second) == s2.charAt(first);
    }

    public static void main(String[] args) {
        System.out.println(areAlmostEqual("bank", "kanb"));   // true
        System.out.println(areAlmostEqual("attack", "defend")); // false
        System.out.println(areAlmostEqual("kelb", "kelb"));   // true (already equal)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only diffs == 0 (already equal) or diffs == 2 with crossed chars succeed.
   A single mismatch is impossible to fix because a swap always changes two positions. */
