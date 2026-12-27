/*
Problem 27: Count Subarrays Where Max Element Appears at Least K Times  [Sliding Window | Medium]
LeetCode: 2962 - https://leetcode.com/problems/count-subarrays-where-max-element-appears-at-least-k-times/

--- PROBLEM STATEMENT ---
You are given an integer array nums and a positive integer k. Return the number of subarrays where
the maximum element of nums appears at least k times in that subarray. A subarray is a contiguous
sequence of elements within an array.

Constraints: 1 <= nums.length <= 10^5, 1 <= nums[i] <= 10^6, 1 <= k <= 10^5.

Example:
  Input: nums = [1,3,2,3,3], k = 2
  Output: 6
  Explanation: The global maximum is 3. Subarrays containing at least two 3's:
  [1,3,2,3], [1,3,2,3,3], [3,2,3], [3,2,3,3], [2,3,3], [3,3]. That's 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First find the global maximum value. Then for every (start, end) subarray pair, count how many
times the maximum appears inside; if that count is >= k, increment the answer. There are O(n^2)
subarrays and counting each is O(n) naively (or O(1) with prefix counts), so O(n^2) time, O(1) or
O(n) space. Too slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Only occurrences of the GLOBAL maximum matter. I slide a window counting how many maxima it
contains. As I expand right and the window first reaches k maxima, every extension to the right of
the current right pointer is also valid, and the number of valid left starting points is fixed by
the left pointer. Concretely, while the window has >= k maxima I advance left (dropping a max when
left passes one); after that, all subarrays starting at any index in [0, left-1] and ending at
right are valid, so I add `left` to the answer for each right. O(n) time, O(1) space.
*/

class CountSubarraysWhereMaxElementAppearsAtLeastKTimes {

    public static long countSubarrays(int[] nums, int k) {
        int maxVal = Integer.MIN_VALUE;
        for (int v : nums) maxVal = Math.max(maxVal, v); // global maximum is what we count

        long ans = 0;
        int left = 0, maxCount = 0;
        for (int right = 0; right < nums.length; right++) {
            if (nums[right] == maxVal) maxCount++;        // a max enters the window
            // shrink left while window still has >= k maxima; each step makes left a valid boundary
            while (maxCount >= k) {
                if (nums[left] == maxVal) maxCount--;
                left++;
            }
            // every start in [0, left-1] gives a subarray ending at right with >= k maxima
            ans += left;
        }
        return ans;
    }

    public static void main(String[] args) {
        System.out.println(countSubarrays(new int[]{1, 3, 2, 3, 3}, 2)); // expect 6
        System.out.println(countSubarrays(new int[]{1, 4, 2, 1}, 3));    // expect 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: After the while-loop, `left` equals the number of valid left boundaries (those we
   already passed), so adding `left` per right counts all qualifying subarrays. Use long for the count. */
