/*
Problem 48: Next Permutation  [Greedy | Medium]
LeetCode: 31 - https://leetcode.com/problems/next-permutation/

--- PROBLEM STATEMENT ---
A permutation of an array is one arrangement of its elements. The "next permutation" is the next
lexicographically greater arrangement. Rearrange `nums` IN PLACE into its next permutation. If no
greater permutation exists (the array is in descending order = the largest arrangement), rearrange
it into the smallest (ascending) order. Must use O(1) extra memory.
Constraints: 1 <= nums.length <= 100, 0 <= nums[i] <= 100.
Example: Input nums = [1,2,3] -> Output [1,3,2]. Input [3,2,1] -> [1,2,3]. Input [1,1,5] -> [1,5,1].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate all n! permutations, sort them lexicographically, find the current one, and return the
next (wrapping to the first if it's the last). This is O(n! * n) time and O(n!) space — utterly
infeasible beyond tiny n, and it doesn't meet the in-place / O(1)-memory requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Classic three-step greedy. (1) Scan from the right to find the first index i where nums[i] <
nums[i+1] — this is the "pivot"; everything to its right is a descending (non-increasing) suffix,
already the largest order. (2) If a pivot exists, scan from the right to find the smallest element
greater than nums[i] and swap them — this makes the prefix the next-greater value. (3) Reverse the
suffix after i to turn it into its smallest (ascending) order. If no pivot exists, just reverse the
whole array. O(n) time, O(1) space.
*/

import java.util.Arrays;

class NextPermutation {
    static void nextPermutation(int[] nums) {
        int n = nums.length;
        int i = n - 2;
        // (1) find the pivot: first index from the right where the order breaks (nums[i] < nums[i+1])
        while (i >= 0 && nums[i] >= nums[i + 1]) i--;

        if (i >= 0) {
            // (2) find the rightmost element greater than the pivot, then swap
            int j = n - 1;
            while (nums[j] <= nums[i]) j--;
            swap(nums, i, j);
        }
        // (3) reverse the suffix after i to get the smallest arrangement of those elements
        reverse(nums, i + 1, n - 1);
    }

    private static void swap(int[] a, int i, int j) { int t = a[i]; a[i] = a[j]; a[j] = t; }

    private static void reverse(int[] a, int l, int r) {
        while (l < r) swap(a, l++, r--);
    }

    public static void main(String[] args) {
        int[] a = {1, 2, 3}; nextPermutation(a); System.out.println(Arrays.toString(a)); // [1,3,2]
        int[] b = {3, 2, 1}; nextPermutation(b); System.out.println(Arrays.toString(b)); // [1,2,3]
        int[] c = {1, 1, 5}; nextPermutation(c); System.out.println(Arrays.toString(c)); // [1,5,1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use >= when finding the pivot to skip equal duplicates; use <= when finding the
   swap target so duplicates don't break the "smallest greater" choice. If no pivot (i == -1), the
   reverse step alone correctly produces the ascending smallest permutation. */
