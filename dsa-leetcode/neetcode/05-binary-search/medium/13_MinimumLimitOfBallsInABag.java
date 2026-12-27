/*
Problem 13: Minimum Limit of Balls in a Bag  [Binary Search | Medium]
LeetCode: 1760 - https://leetcode.com/problems/minimum-limit-of-balls-in-a-bag/

--- PROBLEM STATEMENT ---
You are given an integer array nums where the i-th bag contains nums[i] balls, and an integer
maxOperations. In one operation you take any bag and divide it into two NEW bags with a positive
number of balls each (e.g. a bag of 5 can become 1+4, 2+3, etc.). Your "penalty" is the maximum
number of balls in any bag. Perform at most maxOperations operations to minimize the penalty, and
return the minimum possible penalty.
Constraints: 1 <= nums.length <= 1e5, 1 <= maxOperations, nums[i] <= 1e9.

Example:
  Input: nums = [9], maxOperations = 2
  Output: 3
  Explanation: 9 -> 6+3 (1 op) -> 6 becomes 3+3 (2 ops). Bags are [3,3,3]; penalty = 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to repeatedly find the bag with the most balls (e.g. via a max-heap) and split
it roughly in half, doing this up to maxOperations times, then report the largest remaining bag.
But maxOperations can be huge and each heap operation is O(log n), and greedy halving does not
directly minimize the final maximum optimally without careful counting — making it both slow and
error-prone for the worst cases.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the answer (the penalty / max balls allowed per bag), call it limit, over
[1, max(nums)]. For a candidate limit, a bag with v balls must be split into ceil(v / limit) bags,
which costs ceil(v / limit) - 1 operations. Sum these costs; if total <= maxOperations, limit is
feasible (smaller is monotonically harder) so search lower, else search higher. Feasibility is
monotonic, so binary search applies. Runtime O(n log(maxVal)).
*/

class MinimumLimitOfBallsInABag {

    public int minimumSize(int[] nums, int maxOperations) {
        int lo = 1;                              // penalty must be at least 1
        int hi = 0;
        for (int v : nums) hi = Math.max(hi, v); // upper bound = biggest bag (0 ops)
        while (lo < hi) {                        // binary search on the penalty
            int mid = lo + (hi - lo) / 2;
            if (opsNeeded(nums, mid) <= maxOperations) {
                hi = mid;                        // feasible -> try a tighter (smaller) penalty
            } else {
                lo = mid + 1;                    // too tight -> allow a larger penalty
            }
        }
        return lo;
    }

    // Operations required so that no bag exceeds `limit` balls
    private long opsNeeded(int[] nums, int limit) {
        long ops = 0;
        for (int v : nums) {
            ops += (v + limit - 1) / limit - 1;  // ceil(v/limit) bags => that many - 1 splits
        }
        return ops;
    }

    public static void main(String[] args) {
        MinimumLimitOfBallsInABag s = new MinimumLimitOfBallsInABag();
        System.out.println(s.minimumSize(new int[]{9}, 2));               // 3
        System.out.println(s.minimumSize(new int[]{2, 4, 8, 2}, 4));      // 2
    }
}

/* COMPLEXITY: Time O(n log(maxVal)), Space O(1).
   TIPS/GOTCHAS: Splitting v into k bags of size <= limit takes ceil(v/limit)-1 ops.
   Use long for the op count to avoid overflow when n and values are large. */
