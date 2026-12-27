/*
Problem 15: Delete And Earn  [1-D Dynamic Programming | Medium]
LeetCode: 740 - https://leetcode.com/problems/delete-and-earn/

--- PROBLEM STATEMENT ---
Given an integer array nums, you want to maximize points by performing the
operation any number of times: pick any nums[i], earn nums[i] points, then you
MUST delete every element equal to nums[i] - 1 and every element equal to
nums[i] + 1. Return the maximum number of points you can earn.

Constraints:
  1 <= nums.length <= 2 * 10^4
  1 <= nums[i] <= 10^4

Example:
  Input:  nums = [2,2,3,3,3,4]
  Output: 9   (take all 3s = 9; this deletes all 2s and 4s)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Picking a value v earns v times its count but forbids picking v-1 and v+1, so
choices on adjacent values conflict. A naive approach would try every subset of
distinct values respecting the adjacency constraint, which is exponential in the
number of distinct values. This is exactly the structure of House Robber, just on
value buckets instead of positions, so DP applies.

--- OPTIMAL (how I'd explain it in an interview) ---
Bucket the total points per value: points[v] = v * (count of v). Now picking
value v conflicts only with v-1 and v+1, identical to House Robber over the value
axis 1..maxVal. Run House Robber: take = skip_prev + points[v], skip =
max(take_prev, skip_prev), iterating v from 1 to maxVal. The answer is the max of
the final take/skip. O(n + maxVal) time, O(maxVal) (or O(1)) space.
*/

class DeleteAndEarn {
    public int deleteAndEarn(int[] nums) {
        int maxVal = 0;
        for (int x : nums) maxVal = Math.max(maxVal, x);

        // points[v] = total points earnable from all copies of value v
        long[] points = new long[maxVal + 1];
        for (int x : nums) points[x] += x;

        // House Robber over the value line: adjacent values conflict
        long take = 0;  // best including current value
        long skip = 0;  // best excluding current value
        for (int v = 1; v <= maxVal; v++) {
            long newTake = skip + points[v];      // take v: must have skipped v-1
            long newSkip = Math.max(take, skip);  // skip v: take best of prev
            take = newTake;
            skip = newSkip;
        }
        return (int) Math.max(take, skip);
    }

    public static void main(String[] args) {
        DeleteAndEarn sol = new DeleteAndEarn();
        System.out.println(sol.deleteAndEarn(new int[]{2, 2, 3, 3, 3, 4}));    // 9
        System.out.println(sol.deleteAndEarn(new int[]{3, 4, 2}));             // 6
    }
}

/* COMPLEXITY: Time O(n + maxVal), Space O(maxVal).
   TIPS/GOTCHAS: Key reframe = House Robber on value buckets, not indices; use
   long for points since counts can sum large. Adjacent VALUES (v-1, v+1) conflict. */
