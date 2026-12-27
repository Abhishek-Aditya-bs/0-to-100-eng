/*
Problem 21: Count Number of Nice Subarrays  [Sliding Window | Medium]
LeetCode: 1248 - https://leetcode.com/problems/count-number-of-nice-subarrays/

--- PROBLEM STATEMENT ---
Given an array of integers nums and an integer k. A continuous subarray is called "nice"
if it contains exactly k odd numbers. Return the number of nice subarrays.

Constraints: 1 <= nums.length <= 50000, 1 <= nums[i] <= 10^5, 1 <= k <= nums.length.

Example:
  Input: nums = [1,1,2,1,1], k = 3
  Output: 2
  Explanation: The subarrays with exactly 3 odd numbers are [1,1,2,1] and [1,2,1,1].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index, extend the subarray to the right, counting odd numbers as we go.
Whenever the odd count equals k, increment our answer. We stop a starting index once the odd
count exceeds k. This examines O(n^2) subarrays in the worst case, giving O(n^2) time and O(1)
space. Too slow for n = 50000.

--- OPTIMAL (how I'd explain it in an interview) ---
The key trick is "exactly k = atMost(k) - atMost(k-1)". I write a helper that counts subarrays
with AT MOST k odd numbers using a sliding window: I expand the right pointer, and whenever the
window has more than k odd numbers I shrink from the left. For each right position the number of
valid subarrays ending there is (right - left + 1). Subtracting atMost(k-1) from atMost(k) leaves
subarrays with exactly k odds. This runs in O(n) time, O(1) space.
*/

class CountNumberOfNiceSubarrays {

    // Count subarrays with AT MOST k odd numbers via sliding window.
    private static int atMost(int[] nums, int k) {
        if (k < 0) return 0;            // exactly-k = atMost(k) - atMost(k-1); guard k-1 = -1
        int left = 0, oddCount = 0, res = 0;
        for (int right = 0; right < nums.length; right++) {
            if ((nums[right] & 1) == 1) oddCount++;   // odd contributes to the constraint
            while (oddCount > k) {                     // too many odds -> shrink from left
                if ((nums[left] & 1) == 1) oddCount--;
                left++;
            }
            res += right - left + 1;   // all subarrays ending at right with left boundary >= left
        }
        return res;
    }

    public static int numberOfSubarrays(int[] nums, int k) {
        // exactly k odds = (at most k odds) - (at most k-1 odds)
        return atMost(nums, k) - atMost(nums, k - 1);
    }

    public static void main(String[] args) {
        System.out.println(numberOfSubarrays(new int[]{1, 1, 2, 1, 1}, 3)); // expect 2
        System.out.println(numberOfSubarrays(new int[]{2, 2, 2, 1, 2, 2, 1, 2, 2, 2}, 2)); // expect 16
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The atMost(k)-atMost(k-1) pattern is the workhorse for "exactly k" counting
   problems. Remember to guard k-1 < 0 returning 0. */
