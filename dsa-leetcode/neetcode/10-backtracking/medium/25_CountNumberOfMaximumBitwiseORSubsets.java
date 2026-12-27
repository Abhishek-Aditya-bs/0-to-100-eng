/*
Problem 25: Count Number of Maximum Bitwise-OR Subsets  [Backtracking | Medium]
LeetCode: 2044 - https://leetcode.com/problems/count-number-of-maximum-bitwise-or-subsets/

--- PROBLEM STATEMENT ---
Given an integer array nums, find the maximum possible bitwise OR of a subset of
nums and return the number of different non-empty subsets with that maximum
bitwise OR. Two subsets are considered different if the indices of the chosen
elements differ.

Constraints:
  - 1 <= nums.length <= 16
  - 1 <= nums[i] <= 10^5

Example:
  Input:  nums = [3,1]
  Output: 2
  Explanation: The maximum OR is 3. Subsets with OR == 3: [3] and [3,1].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since OR only ever adds bits, the maximum OR is simply the OR of ALL elements.
Brute force: enumerate all 2^n subsets, compute each subset's OR, track the
maximum and count how many subsets achieve it. With n <= 16 that's at most 65536
subsets, each OR taking O(n) to recompute from scratch -> O(n * 2^n). Totally
fine here but recomputing the OR per subset is slightly wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the maximum OR equals the OR of the whole array (OR is monotonic —
adding elements can only set more bits, never clear them). So I compute maxOr =
OR of all elements once, then backtrack/DFS over include-or-skip choices,
carrying the running OR incrementally (O(1) per step). Whenever a non-empty
subset's running OR equals maxOr, increment the count. Carrying the OR avoids the
O(n) recompute, giving O(2^n). (A bitmask loop with the same incremental idea
also works.)
*/

class CountNumberOfMaximumBitwiseORSubsets {

    private int maxOr = 0;
    private int count = 0;

    public int countMaxOrSubsets(int[] nums) {
        // Maximum achievable OR is the OR of every element (OR only adds bits).
        for (int x : nums) maxOr |= x;
        // DFS over include/skip choices, carrying the running OR.
        dfs(nums, 0, 0, 0);
        return count;
    }

    // currentOr = OR of chosen elements so far; chosen = how many picked (skip empty set).
    private void dfs(int[] nums, int idx, int currentOr, int chosen) {
        if (idx == nums.length) {
            // Count non-empty subsets whose OR hits the maximum.
            if (chosen > 0 && currentOr == maxOr) count++;
            return;
        }
        // Skip nums[idx].
        dfs(nums, idx + 1, currentOr, chosen);
        // Include nums[idx]: OR it into the running value (O(1)).
        dfs(nums, idx + 1, currentOr | nums[idx], chosen + 1);
    }

    public static void main(String[] args) {
        CountNumberOfMaximumBitwiseORSubsets sol = new CountNumberOfMaximumBitwiseORSubsets();
        System.out.println(sol.countMaxOrSubsets(new int[]{3, 1}));            // 2
        System.out.println(new CountNumberOfMaximumBitwiseORSubsets()
                .countMaxOrSubsets(new int[]{3, 2, 1, 5}));                    // 6
    }
}

/* COMPLEXITY: Time O(2^n), Space O(n) recursion depth.
   TIPS/GOTCHAS: The max OR is just OR of all elements — don't search for it.
   Carry the running OR incrementally instead of recomputing per subset. */
