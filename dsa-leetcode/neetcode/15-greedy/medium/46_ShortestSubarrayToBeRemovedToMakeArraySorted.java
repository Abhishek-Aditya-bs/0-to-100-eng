/*
Problem 46: Shortest Subarray to be Removed to Make Array Sorted  [Greedy | Medium]
LeetCode: 1574 - https://leetcode.com/problems/shortest-subarray-to-be-removed-to-make-array-sorted/

--- PROBLEM STATEMENT ---
Given an integer array `arr`, remove a SUBARRAY (a contiguous block, possibly empty) so that the
remaining elements are non-decreasing. Return the length of the shortest such subarray to remove.
Constraints: 1 <= arr.length <= 10^5, 0 <= arr[i] <= 10^9.
Example: Input arr = [1,2,3,10,4,2,3,5] -> Output 3
  (remove [10,4,2] -> remaining [1,2,3,3,5] is sorted; length removed = 3).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every possible subarray (i, j) to remove, then check whether the concatenation of arr[0..i-1]
and arr[j+1..n-1] is non-decreasing. There are O(n^2) subarrays and each check is O(n), giving
O(n^3) (or O(n^2) with precomputation). Far too slow for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Find the longest non-decreasing PREFIX (ending at index left) and the longest non-decreasing
SUFFIX (starting at index right). If left reaches the end the array is already sorted (remove 0).
Otherwise the answer is at most removing everything after the prefix or before the suffix. To do
better, use two pointers: for each prefix end i, advance a suffix pointer j until arr[i] <= arr[j],
meaning we can keep prefix[0..i] and suffix[j..n-1]; the removed length is j - i - 1. Take the
minimum. This is O(n) time, O(1) space.
*/

class ShortestSubarrayToBeRemovedToMakeArraySorted {
    static int findLengthOfShortestSubarray(int[] arr) {
        int n = arr.length;
        int left = 0;
        while (left + 1 < n && arr[left] <= arr[left + 1]) left++; // longest sorted prefix end
        if (left == n - 1) return 0;                                // already fully sorted

        int right = n - 1;
        while (right > 0 && arr[right - 1] <= arr[right]) right--;   // longest sorted suffix start

        // Option 1: keep only the prefix (remove everything after left) OR only the suffix.
        int res = Math.min(n - left - 1, right);

        // Option 2: merge prefix[0..i] with suffix[j..n-1] where arr[i] <= arr[j].
        int i = 0, j = right;
        while (i <= left && j < n) {
            if (arr[i] <= arr[j]) {
                res = Math.min(res, j - i - 1); // removed block is between i and j (exclusive)
                i++;                             // try keeping a longer prefix
            } else {
                j++;                             // need a larger suffix element to attach to
            }
        }
        return res;
    }

    public static void main(String[] args) {
        System.out.println(findLengthOfShortestSubarray(new int[]{1, 2, 3, 10, 4, 2, 3, 5})); // 3
        System.out.println(findLengthOfShortestSubarray(new int[]{5, 4, 3, 2, 1}));           // 4
        System.out.println(findLengthOfShortestSubarray(new int[]{1, 2, 3}));                 // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use <= (non-decreasing allows equal). Early-return 0 if the prefix covers the
   whole array. The two-pointer merge only ever advances, so it's linear; the removed length is
   j - i - 1 (the gap strictly between the kept prefix end i and kept suffix start j). */
