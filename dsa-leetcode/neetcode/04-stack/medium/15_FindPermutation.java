/*
Problem 15: Find Permutation  [Stack | Medium]
LeetCode: 484 - https://leetcode.com/problems/find-permutation/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A permutation perm of n integers (all integers in range [1, n]) can be encoded as a
string s of length n-1 over the alphabet {'I','D'}:
  - 'I' (Increasing) means perm[i+1] > perm[i].
  - 'D' (Decreasing) means perm[i+1] < perm[i].
Given the signature string s, reconstruct and return the LEXICOGRAPHICALLY SMALLEST
permutation perm that matches it.
Constraints: 1 <= s.length <= 10000; s contains only 'I' and 'D'. Result length = n = s.length()+1.

Example:
  Input:  s = "DI"
  Output: [2, 1, 3]
  (Both [2,1,3] and [3,1,2] match "DI"; the smallest lexicographically is [2,1,3].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to generate every permutation of [1..n], test each one against the
signature in lexicographic order, and return the first that matches. Generating all
permutations is O(n!) time and the matching check is O(n) each, which is utterly
infeasible for n up to 10001. Even backtracking that prunes invalid prefixes still has
exponential worst case. So we need a direct constructive method instead of search.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: to stay lexicographically smallest, start from the identity array
[1,2,...,n], which is already the smallest possible. The only thing forcing us away from
it is a run of consecutive 'D's, which requires a strictly decreasing block. For each
maximal run of 'D's spanning indices [i..j], reverse that subarray segment of the
identity array; reversing the smallest available contiguous block keeps the overall
result lexicographically minimal while satisfying the decreases. A stack makes this
explicit: push numbers, and whenever we hit an 'I' (or the end), pop them out so each 'D'
run gets emitted in reversed order. Time O(n), space O(n).
*/

import java.util.Arrays;
import java.util.Deque;
import java.util.ArrayDeque;

class FindPermutation {

    // Stack-based construction: push 1..n; flush the stack on every 'I' and at the end.
    // A 'D' keeps numbers stacked so they pop out in reverse (decreasing) order.
    public int[] findPermutation(String s) {
        int n = s.length() + 1;             // result has one more element than the signature
        int[] res = new int[n];
        Deque<Integer> stack = new ArrayDeque<>();
        int idx = 0;                        // write position into res

        for (int i = 1; i <= n; i++) {
            stack.push(i);                  // always stage the current number
            // Flush when we are NOT in the middle of a 'D' run:
            // i.e. at the very end (i == n) or when the signature char at i-1 is 'I'.
            if (i == n || s.charAt(i - 1) == 'I') {
                while (!stack.isEmpty()) {  // pop staged numbers -> reversed (handles 'D' runs)
                    res[idx++] = stack.pop();
                }
            }
        }
        return res;
    }

    public static void main(String[] args) {
        FindPermutation sol = new FindPermutation();
        System.out.println(Arrays.toString(sol.findPermutation("DI")));   // [2, 1, 3]
        System.out.println(Arrays.toString(sol.findPermutation("I")));    // [1, 2]
        System.out.println(Arrays.toString(sol.findPermutation("DDIIDI"))); // [3, 2, 1, 4, 6, 5, 7]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack/result.
   TIPS/GOTCHAS: Reverse only the contiguous 'D' run to keep lexicographic minimality;
   an in-place "reverse the [i..j] block of identity array" approach is an equivalent O(n) trick. */
