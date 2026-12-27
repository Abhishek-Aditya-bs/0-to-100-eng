/*
Problem 08: Make Two Arrays Equal by Reversing Subarrays  [Greedy | Easy]
LeetCode: 1460 - https://leetcode.com/problems/make-two-arrays-equal-by-reversing-subarrays/

--- PROBLEM STATEMENT ---
You are given two integer arrays `target` and `arr` of the same length. In one operation you
may reverse ANY non-empty subarray of `arr`. You may apply this operation any number of
times. Return true if you can make `arr` equal to `target`, otherwise false.
Constraints: target.length == arr.length, 1 <= length <= 1000, 1 <= values <= 1000.
Example: Input target = [1,2,3,4], arr = [2,4,1,3] -> Output true
(e.g. reverse [2,4,1] -> [1,4,2,3], then reverse [4,2] -> [1,2,4,3], then [4,3] -> [1,2,3,4]).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat it as a search/BFS over all reachable arrangements of `arr` by repeatedly reversing
subarrays, checking whether `target` is reachable. The reachable-state space is enormous
(up to all permutations, n! states) so this blows up immediately for n up to 1000. The key
realization is that subarray reversals are powerful enough to realize ANY permutation.

--- OPTIMAL (how I'd explain it in an interview) ---
Reversing subarrays (in particular adjacent swaps, which are length-2 reversals) lets us
achieve any permutation of `arr`. So `arr` can be rearranged into `target` if and only if
the two arrays are permutations of each other — i.e. they contain the same multiset of
values. I just compare element frequencies: count occurrences in `target`, decrement for
each element of `arr`, and verify all counts return to zero (lengths already match). Using a
fixed-size count array (values <= 1000) gives O(n) time, O(1) space.
*/

import java.util.Arrays;

class MakeTwoArraysEqualByReversingSubarrays {
    static boolean canBeEqual(int[] target, int[] arr) {
        if (target.length != arr.length) return false;
        int[] count = new int[1001]; // values are in [1, 1000]
        for (int t : target) count[t]++;   // tally target
        for (int a : arr) count[a]--;       // remove arr's contribution
        for (int c : count) if (c != 0) return false; // mismatched multiset
        return true;                        // identical multisets => reachable
    }

    public static void main(String[] args) {
        System.out.println(canBeEqual(new int[]{1, 2, 3, 4}, new int[]{2, 4, 1, 3})); // true
        System.out.println(canBeEqual(new int[]{7}, new int[]{7}));                   // true
        System.out.println(canBeEqual(new int[]{3, 7, 9}, new int[]{3, 7, 11}));      // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 1001-size count array). Sorting both and
   comparing (Arrays.sort + Arrays.equals) also works in O(n log n).
   TIPS/GOTCHAS: Subarray reversal can realize ANY permutation, so the problem reduces to
   "are these the same multiset?" — no need to simulate any reversals. */
