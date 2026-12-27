/*
Problem 74: Relative Sort Array  [Arrays & Hashing | Easy]
LeetCode: 1122 - https://leetcode.com/problems/relative-sort-array/

--- PROBLEM STATEMENT ---
Given two arrays arr1 and arr2, where the elements of arr2 are distinct and every
element of arr2 also appears in arr1, sort the elements of arr1 so their relative
ordering matches arr2. Elements of arr1 that do NOT appear in arr2 are placed at
the end in ascending order.

Constraints:
- 1 <= arr1.length, arr2.length <= 1000
- 0 <= arr1[i], arr2[i] <= 1000
- All elements of arr2 are distinct and each appears in arr1.

Example:
Input:  arr1 = [2,3,1,3,2,4,6,7,9,2,19], arr2 = [2,1,4,3,9,6]
Output: [2,2,2,1,4,3,3,9,6,7,19]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A general approach is a custom comparator: for two values, look up each one's rank
in arr2 (its position, or +infinity if absent). If both have a defined rank, sort
by rank; if both are absent, sort numerically; if one is absent it goes after.
Sorting with a comparator that does map lookups is O(n log n) time and O(n) space,
which is fine, but it needs boxing to Integer[] to use a comparator.

--- OPTIMAL (how I'd explain it in an interview) ---
Because values are bounded by 1000, use counting sort. Count occurrences of every
value in arr1 in a size-1001 array. Then walk arr2 in order and emit each value as
many times as it was counted (zeroing the count). Finally walk the count array from
0..1000 and emit any leftover values (those not in arr2) in ascending order. This is
O(n + k) time where k is the value range, with no comparator overhead.
*/

import java.util.Arrays;

class RelativeSortArray {

    static int[] relativeSortArray(int[] arr1, int[] arr2) {
        int[] count = new int[1001];          // counts for values 0..1000
        for (int v : arr1) count[v]++;        // tally every element of arr1

        int[] result = new int[arr1.length];
        int idx = 0;

        // 1) emit values in the exact order they appear in arr2
        for (int v : arr2) {
            while (count[v] > 0) {
                result[idx++] = v;
                count[v]--;                   // consume one occurrence
            }
        }
        // 2) emit remaining values (not in arr2) in ascending numeric order
        for (int v = 0; v <= 1000; v++) {
            while (count[v] > 0) {
                result[idx++] = v;
                count[v]--;
            }
        }
        return result;
    }

    public static void main(String[] args) {
        int[] arr1 = {2,3,1,3,2,4,6,7,9,2,19};
        int[] arr2 = {2,1,4,3,9,6};
        System.out.println(Arrays.toString(relativeSortArray(arr1, arr2)));
        // [2, 2, 2, 1, 4, 3, 3, 9, 6, 7, 19]
    }
}

/* COMPLEXITY: Time O(n + k), Space O(k) where k = 1001 value range.  TIPS/GOTCHAS:
   Counting sort beats a comparator here because values are small and bounded;
   leftover values come out sorted "for free" by scanning the count array in order. */
