/*
Problem 09: Shortest Subarray With OR at Least K II  [Bit Manipulation | Medium]
LeetCode: 3097 - https://leetcode.com/problems/shortest-subarray-with-or-at-least-k-ii/

--- PROBLEM STATEMENT ---
You are given an array nums of non-negative integers and an integer k. An array is called
special if the bitwise OR of all of its elements is at least k. Return the length of the
shortest special non-empty subarray of nums, or -1 if no special subarray exists.

Constraints:
  1 <= nums.length <= 2 * 10^5
  0 <= nums[i] <= 10^9   (fits in 32 bits)
  0 <= k <= 10^9

Example:
  Input:  nums = [2,1,8], k = 10
  Output: 3   ([2,1,8] -> OR = 11 >= 10)
  Input:  nums = [1,2,3], k = 2  ->  1  ([3] alone has OR 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Examine every subarray (left, right), compute its OR, and track the shortest whose OR >= k.
Computing each OR incrementally gives O(n^2) time. With n up to 2e5 that is up to 4e10 ops,
far too slow. The complication is that OR has no inverse, so unlike sum or XOR you cannot
"remove" an element from a running OR by a simple operation - which is what makes a plain
sliding window tricky.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sliding window with a per-bit count array of size 32. As right expands, add nums[right]
by incrementing the counter for each of its set bits; the window's OR has a bit set iff that
bit's count is > 0. When the window OR >= k, shrink from the left, decrementing bit counters,
recording the shortest valid length. This works because OR is monotonic as the window grows,
and the per-bit counts let us "undo" an element's contribution on removal. O(n * 32) time,
O(32) space.
*/

class ShortestSubarrayWithORAtLeastKII {
    private int[] bitCount = new int[32];

    public int minimumSubarrayLength(int[] nums, int k) {
        int n = nums.length, left = 0, best = Integer.MAX_VALUE;
        for (int right = 0; right < n; right++) {
            add(nums[right]); // expand window: register set bits of nums[right]
            // Shrink while the window OR already meets the threshold.
            while (left <= right && currentOr() >= k) {
                best = Math.min(best, right - left + 1);
                remove(nums[left]); // un-register set bits as we drop the left element
                left++;
            }
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    private void add(int x) {
        for (int b = 0; b < 32; b++) if ((x & (1 << b)) != 0) bitCount[b]++;
    }

    private void remove(int x) {
        for (int b = 0; b < 32; b++) if ((x & (1 << b)) != 0) bitCount[b]--;
    }

    // OR of the window: bit b is set iff at least one element in the window has it.
    private int currentOr() {
        int or = 0;
        for (int b = 0; b < 32; b++) if (bitCount[b] > 0) or |= (1 << b);
        return or;
    }

    public static void main(String[] args) {
        ShortestSubarrayWithORAtLeastKII s = new ShortestSubarrayWithORAtLeastKII();
        System.out.println(s.minimumSubarrayLength(new int[]{2,1,8}, 10)); // 3
        System.out.println(new ShortestSubarrayWithORAtLeastKII()
            .minimumSubarrayLength(new int[]{1,2,3}, 2));                  // 1
        System.out.println(new ShortestSubarrayWithORAtLeastKII()
            .minimumSubarrayLength(new int[]{1,2}, 0));                    // 1 (k=0, any single element)
    }
}

/* COMPLEXITY: Time O(n * 32), Space O(32).
   TIPS/GOTCHAS: OR has no inverse, so track per-bit counts to make removals reversible.
   Edge case: k == 0 is satisfied by any single element, so the answer is 1. */
