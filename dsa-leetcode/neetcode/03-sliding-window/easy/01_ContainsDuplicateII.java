/*
Problem 01: Contains Duplicate II  [Sliding Window | Easy]
LeetCode: 219 - https://leetcode.com/problems/contains-duplicate-ii/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return true if there are two
DISTINCT indices i and j in the array such that nums[i] == nums[j] AND
abs(i - j) <= k.

Key constraints:
  - 1 <= nums.length <= 10^5
  - -10^9 <= nums[i] <= 10^9
  - 0 <= k <= 10^5

Example:
  Input:  nums = [1,2,3,1], k = 3
  Output: true   (nums[0] == nums[3] == 1 and |0 - 3| = 3 <= 3)

  Input:  nums = [1,0,1,1], k = 1
  Output: true   (nums[2] == nums[3] == 1 and |2 - 3| = 1 <= 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every index i, scan forward up to k positions (j from i+1 to i+k, bounded by
the array end) and check whether any of those values equals nums[i]. If a match
is found within the window, return true. This nested scan is O(n*k) time and
O(1) space. It works but degrades badly when k is large (near n), approaching
O(n^2), which is too slow for the 10^5 constraints.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a sliding window of the last k indices using a HashSet that holds the
values currently inside the window. As I move right and add nums[i], if the set
already contains nums[i], a duplicate exists within distance k, so return true.
To keep the window size at most k, once the set grows beyond k elements I remove
the value that just fell out of range (nums[i - k]). This gives O(n) time and
O(min(n, k)) space, since the set never holds more than k entries.
*/

import java.util.HashSet;
import java.util.Set;

class ContainsDuplicateII {

    public boolean containsNearbyDuplicate(int[] nums, int k) {
        // Set holds the values within the current window of size at most k.
        Set<Integer> window = new HashSet<>();

        for (int i = 0; i < nums.length; i++) {
            // If the value is already in the window, a duplicate is within distance k.
            if (window.contains(nums[i])) {
                return true;
            }
            // Add current value to the window.
            window.add(nums[i]);
            // Shrink the window: drop the element that is now more than k indices behind.
            if (window.size() > k) {
                window.remove(nums[i - k]);
            }
        }
        return false; // No qualifying pair found.
    }

    public static void main(String[] args) {
        ContainsDuplicateII sol = new ContainsDuplicateII();

        System.out.println(sol.containsNearbyDuplicate(new int[]{1, 2, 3, 1}, 3)); // true
        System.out.println(sol.containsNearbyDuplicate(new int[]{1, 0, 1, 1}, 1)); // true
        System.out.println(sol.containsNearbyDuplicate(new int[]{1, 2, 3, 1, 2, 3}, 2)); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(min(n, k)).
   TIPS/GOTCHAS: Window contains VALUES not indices; remove nums[i-k] (not nums[i-k-1])
   so the set stays exactly size k. Edge case k=0 never finds a pair (distinct indices needed). */
