/*
Problem 14: K-th Symbol in Grammar  [Two Pointers | Medium]
LeetCode: 779 - https://leetcode.com/problems/k-th-symbol-in-grammar/

--- PROBLEM STATEMENT ---
We build a table of n rows (1-indexed). The first row is a single 0. For each subsequent row,
we look at the previous row and replace every occurrence of 0 with "01" and every occurrence
of 1 with "10". Given two integers n and k (both 1-indexed), return the k-th (1-indexed) symbol
in the n-th row.

Key constraints:
  - 1 <= n <= 30
  - 1 <= k <= 2^(n-1)

Example:
  Input:  n = 2, k = 1   -> row1 = "0", row2 = "01"  -> Output: 0
  Input:  n = 2, k = 2   -> Output: 1
  Input:  n = 4, k = 5   -> rows: 0 / 01 / 0110 / 01101001 -> 5th char = 1 -> Output: 1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to actually build the string row by row, doubling its length each step
(0->01, 1->10), until we have row n, then index position k. Row n has 2^(n-1) characters, so for
n up to 30 that is ~5*10^8 characters — far too much memory and time. We need to compute the
single symbol without materializing the row.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: each symbol at position k in row n descends from its PARENT at position
ceil(k/2) = (k+1)/2 in row n-1. A child is identical to its parent if it is the FIRST child
(odd k) and is the COMPLEMENT if it is the SECOND child (even k). So I walk UP the implicit
binary tree from (n,k) toward the root (1,1) using two "coordinates" (row, position), flipping a
parity bit each time k is even. The root symbol is 0, then I apply the accumulated number of
flips. This is O(n) time, O(1) space — essentially a two-pointer-style traversal over (n,k).
*/

class KthSymbolInGrammar {

    public int kthGrammar(int n, int k) {
        int flips = 0;                             // count of "complement" steps on the way up
        // walk from row n up to row 1, tracking position k in each row
        while (n > 1) {
            // if k is even it is the SECOND child -> it is the complement of its parent
            if (k % 2 == 0) flips++;
            k = (k + 1) / 2;                       // move to parent's position (ceil(k/2))
            n--;                                   // move up one row
        }
        // root symbol is 0; each flip toggles it. Even flips -> 0, odd flips -> 1.
        return flips % 2;
    }

    public static void main(String[] args) {
        KthSymbolInGrammar sol = new KthSymbolInGrammar();

        System.out.println(sol.kthGrammar(1, 1)); // 0
        System.out.println(sol.kthGrammar(2, 1)); // 0
        System.out.println(sol.kthGrammar(2, 2)); // 1
        System.out.println(sol.kthGrammar(4, 5)); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Parent index is (k+1)/2 (ceil). A symbol equals its parent when k is odd
   (first child) and is the complement when k is even (second child). Only parity of flips matters. */
