/*
Problem 10: House Robber IV  [Binary Search | Medium]
LeetCode: 2560 - https://leetcode.com/problems/house-robber-iv/

--- PROBLEM STATEMENT ---
There are n houses in a row; nums[i] is the amount of money in the i-th house. A robber will
rob AT LEAST k houses, and cannot rob two ADJACENT houses. The "capability" of the robber is
the maximum amount stolen from any single house among the robbed ones. Return the MINIMUM
possible capability over all valid ways to rob at least k non-adjacent houses.
Constraints: 1 <= nums.length <= 10^5 ; 1 <= nums[i] <= 10^9 ; 1 <= k <= ceil(n/2).
Example:
  Input:  nums = [2,3,5,9], k = 2
  Output: 5  (rob houses with 2 and 5, or 3 and 9 -> min over the max-per-plan is 5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every subset of at least k non-adjacent houses, compute the maximum house value in
each, and take the minimum of those maxima. The number of subsets is exponential, so this is
hopeless beyond tiny inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the ANSWER (the capability cap) over [min(nums), max(nums)]. For a candidate
cap, greedily count how many non-adjacent houses have value <= cap: scan left to right, and
whenever a house qualifies (value <= cap) rob it and skip the next house. If we can pick >= k
such houses the cap is feasible (rob smaller, hi = mid), otherwise it's too tight (lo = mid+1).
Feasibility is monotonic in cap, so binary search converges in O(n log(maxVal)) time, O(1) space.
*/

class HouseRobberIV {

    public int minCapability(int[] nums, int k) {
        int lo = Integer.MAX_VALUE, hi = 0;
        for (int v : nums) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (canRob(nums, mid) >= k) hi = mid; // feasible -> try a lower capability
            else lo = mid + 1;                     // too tight -> raise the cap
        }
        return lo;
    }

    // Max non-adjacent houses with value <= cap (greedy: take, then skip neighbor).
    private int canRob(int[] nums, int cap) {
        int count = 0;
        for (int i = 0; i < nums.length; i++) {
            if (nums[i] <= cap) {
                count++;
                i++; // skip the adjacent house
            }
        }
        return count;
    }

    public static void main(String[] args) {
        HouseRobberIV s = new HouseRobberIV();
        System.out.println(s.minCapability(new int[]{2, 3, 5, 9}, 2)); // 5
        System.out.println(s.minCapability(new int[]{2, 7, 9, 3, 1}, 2)); // 2
    }
}

/* COMPLEXITY: Time O(n log(maxVal)), Space O(1).
   TIPS/GOTCHAS: Binary search the ANSWER (capability), not an index; the greedy "take + skip
   next" is optimal because taking an eligible house early never reduces future options. */
