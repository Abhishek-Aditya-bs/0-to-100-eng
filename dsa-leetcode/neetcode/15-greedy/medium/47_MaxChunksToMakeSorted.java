/*
Problem 47: Max Chunks To Make Sorted  [Greedy | Medium]
LeetCode: 769 - https://leetcode.com/problems/max-chunks-to-make-sorted/

--- PROBLEM STATEMENT ---
You are given an integer array `arr` of length n that is a permutation of [0, 1, ..., n-1]. We
split the array into some number of "chunks" (contiguous, non-empty partitions), and sort each
chunk individually. After concatenating the sorted chunks the whole array must become sorted
[0,1,...,n-1]. Return the LARGEST number of chunks we can make.
Constraints: n == arr.length, 1 <= n <= 10, arr is a permutation of [0..n-1].
Example: Input arr = [1,0,2,3,4] -> Output 4
  (chunks [1,0],[2],[3],[4] -> after sorting each -> 0,1,2,3,4).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try every way to partition the array into contiguous chunks (2^(n-1) partitions), and
for each, sort the chunks and verify the concatenation is fully sorted, keeping the partition with
the most chunks. That is exponential in n. While n is tiny here, the pattern generalizes badly and
misses the clean greedy invariant.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the array is a permutation of 0..n-1, a prefix arr[0..i] can be its own self-contained
chunk iff it contains exactly the values {0,1,...,i}, which happens iff the MAXIMUM of the prefix
equals i. So scan left to right tracking the running max; every time runningMax == currentIndex
we can cut a chunk boundary here. Count those boundaries. This is O(n) time and O(1) space — a
single greedy pass.
*/

class MaxChunksToMakeSorted {
    static int maxChunksToSorted(int[] arr) {
        int chunks = 0;
        int max = 0;                       // running maximum of the current prefix
        for (int i = 0; i < arr.length; i++) {
            max = Math.max(max, arr[i]);
            // prefix 0..i holds exactly {0..i} iff its max is i -> safe to cut a chunk here
            if (max == i) chunks++;
        }
        return chunks;
    }

    public static void main(String[] args) {
        System.out.println(maxChunksToSorted(new int[]{1, 0, 2, 3, 4})); // 4
        System.out.println(maxChunksToSorted(new int[]{4, 3, 2, 1, 0})); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: This relies on arr being a permutation of 0..n-1, so max(prefix)==index is the
   exact boundary test. (The sibling problem 768 with duplicates needs prefix-max <= suffix-min
   instead.) */
