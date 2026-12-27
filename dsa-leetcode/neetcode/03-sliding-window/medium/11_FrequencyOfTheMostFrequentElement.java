/*
Problem 11: Frequency of The Most Frequent Element  [Sliding Window | Medium]
LeetCode: 1838 - https://leetcode.com/problems/frequency-of-the-most-frequent-element/

--- PROBLEM STATEMENT ---
The frequency of an element is the number of times it occurs in an array.
You are given an integer array nums and an integer k. In one operation you can
choose an index of nums and increment the element at that index by 1.
Return the maximum possible frequency of an element after performing at most k operations.

Constraints: 1 <= nums.length <= 1e5; 1 <= nums[i] <= 1e5; 1 <= k <= 1e5.

Example:
  Input:  nums = [1,2,4], k = 5
  Output: 3
  Explanation: Increment 1 three times (->4) and 2 twice (->4). All equal 4, freq = 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each possible target value (each element after sorting), try to raise the
elements just below it up to that target, greedily picking the largest ones first
because they are cheapest to lift. For every target we recount the cost from scratch,
which is O(n) per target and O(n^2) overall. Sorting is O(n log n). This is too slow
for n = 1e5 because of the repeated cost recomputation.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array. The best target to "equalize toward" is always the rightmost element
of a contiguous window (since lifting smaller numbers up to the max in the window is
cheapest). Slide a window [l..r]: to make every element equal nums[r], the cost is
nums[r]*windowLen - windowSum. Maintain a running windowSum; while cost exceeds k,
shrink from the left. The answer is the largest window size seen. O(n log n) total.
*/

import java.util.Arrays;

class FrequencyOfTheMostFrequentElement {

    public int maxFrequency(int[] nums, int k) {
        Arrays.sort(nums);                 // group close values together
        long windowSum = 0;                // sum of current window (use long to avoid overflow)
        int left = 0, best = 1;
        for (int right = 0; right < nums.length; right++) {
            windowSum += nums[right];      // extend window to include nums[right] as the target
            // cost to raise every element in window up to nums[right]
            // = nums[right]*count - windowSum
            while ((long) nums[right] * (right - left + 1) - windowSum > k) {
                windowSum -= nums[left];   // shrink: window too expensive
                left++;
            }
            best = Math.max(best, right - left + 1); // window length = achievable frequency
        }
        return best;
    }

    public static void main(String[] args) {
        FrequencyOfTheMostFrequentElement s = new FrequencyOfTheMostFrequentElement();
        System.out.println(s.maxFrequency(new int[]{1, 2, 4}, 5));        // 3
        System.out.println(s.maxFrequency(new int[]{1, 4, 8, 13}, 5));    // 2
    }
}

/* COMPLEXITY: Time O(n log n) for sort + O(n) sliding window, Space O(1) extra.
   TIPS/GOTCHAS: Use long for windowSum and the cost product (1e5*1e5 overflows int). Sorting is essential so the window max is always nums[right]. */
