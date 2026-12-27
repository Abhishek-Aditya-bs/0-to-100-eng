/*
Problem 04: Maximum Score of a Good Subarray  [Greedy | Hard]
LeetCode: 1793 - https://leetcode.com/problems/maximum-score-of-a-good-subarray/

--- PROBLEM STATEMENT ---
You are given an array nums (0-indexed) and an integer k. The score of a
subarray (i, j) where i <= j is min(nums[i..j]) * (j - i + 1). A subarray is
"good" if it contains index k, i.e. i <= k <= j. Return the MAXIMUM possible
score of a good subarray.

Constraints: 1 <= nums.length <= 10^5 ; 1 <= nums[i] <= 2*10^4 ; 0 <= k < n.

Example:
  Input:  nums = [1,4,3,7,4,5], k = 3
  Output: 15
  Best good subarray is (1,5): min(4,3,7,4,5)=3, length 5 -> 3*5 = 15.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every pair (i, j) with i <= k <= j. For each, compute the minimum of
the subarray and multiply by its length, tracking the best. There are O(n^2)
such subarrays and computing each minimum naively adds another factor, so it's
O(n^3) (or O(n^2) if you extend the min incrementally). Either way it's far too
slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a two-pointer greedy expansion centered at k. Start with i = j = k and the
current minimum = nums[k]. At each step we must include k, so we only grow the
window outward. Greedily expand toward the side whose neighbor value is LARGER
(extend toward nums[i-1] vs nums[j+1], picking the bigger to keep the min as
high as possible). After extending, update curMin = min(curMin, newValue) and
update the answer with curMin * (j - i + 1). Continue until both ends hit the
array bounds. This single O(n) sweep finds the optimum.
*/

class MaximumScoreOfAGoodSubarray {
    public int maximumScore(int[] nums, int k) {
        int n = nums.length;
        int i = k, j = k;
        int curMin = nums[k];
        int best = curMin; // window of just [k,k]

        // Expand outward until both boundaries are reached.
        while (i > 0 || j < n - 1) {
            // Look at the candidate values on each side (treat out-of-range as -1).
            int left = (i > 0) ? nums[i - 1] : -1;
            int right = (j < n - 1) ? nums[j + 1] : -1;

            // Greedily step toward the larger neighbor to keep the min high.
            if (left >= right) {
                i--;
                curMin = Math.min(curMin, nums[i]);
            } else {
                j++;
                curMin = Math.min(curMin, nums[j]);
            }
            // Score for the current good window.
            best = Math.max(best, curMin * (j - i + 1));
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumScoreOfAGoodSubarray s = new MaximumScoreOfAGoodSubarray();
        System.out.println(s.maximumScore(new int[]{1, 4, 3, 7, 4, 5}, 3)); // 15
        System.out.println(s.maximumScore(new int[]{5, 5, 4, 5, 4, 1, 1, 1}, 0)); // 20
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Always include k, so only expand—never shrink. Picking the
   larger neighbor each step is the greedy choice that maximizes the running min. */
