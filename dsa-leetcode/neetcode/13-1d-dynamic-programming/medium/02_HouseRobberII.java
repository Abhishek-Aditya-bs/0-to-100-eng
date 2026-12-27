/*
Problem 02: House Robber II  [1-D Dynamic Programming | Medium]
LeetCode: 213 - https://leetcode.com/problems/house-robber-ii/

--- PROBLEM STATEMENT ---
Same rules as House Robber (no two adjacent houses), but now the houses are arranged
in a CIRCLE: the first and last houses are adjacent to each other. Return the maximum
amount you can rob without alerting the police.
Constraints: 1 <= nums.length <= 100; 0 <= nums[i] <= 1000.

Example:
  Input:  nums = [2,3,2]
  Output: 3      (cannot rob house 0 and house 2 together since they're adjacent)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is the same exponential recursion as House Robber I, but with the
extra circular constraint baked into every branch (track whether house 0 was robbed so
the last house is forbidden). This still explores all non-adjacent subsets, costing
O(2^n) time. The circular adjacency just adds bookkeeping; it doesn't reduce the blowup.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the circle means house 0 and house n-1 can never both be robbed. So split
into two independent linear problems: (a) rob houses 0..n-2 (exclude the last), and
(b) rob houses 1..n-1 (exclude the first). Each subproblem is plain House Robber I solved
in O(n)/O(1). The answer is the max of the two. Handle the single-house edge case
(length 1) separately by returning nums[0].
*/

class HouseRobberII {

    public int rob(int[] nums) {
        if (nums.length == 1) return nums[0]; // circle of one: just take it
        // Case A: skip last house; Case B: skip first house. Take the better.
        return Math.max(
                robLinear(nums, 0, nums.length - 2),
                robLinear(nums, 1, nums.length - 1));
    }

    // Standard House Robber I over the inclusive range [lo, hi]
    private int robLinear(int[] nums, int lo, int hi) {
        int rob1 = 0, rob2 = 0;
        for (int i = lo; i <= hi; i++) {
            int newMax = Math.max(rob1 + nums[i], rob2);
            rob1 = rob2;
            rob2 = newMax;
        }
        return rob2;
    }

    public static void main(String[] args) {
        HouseRobberII s = new HouseRobberII();
        System.out.println(s.rob(new int[]{2, 3, 2}));    // 3
        System.out.println(s.rob(new int[]{1, 2, 3, 1})); // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Don't forget the length==1 base case (the [0..n-2] range would be empty
   and the [1..n-1] range would also be empty, returning 0 incorrectly). */
