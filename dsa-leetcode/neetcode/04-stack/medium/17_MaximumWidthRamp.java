/*
Problem 17: Maximum Width Ramp  [Stack | Medium]
LeetCode: 962 - https://leetcode.com/problems/maximum-width-ramp/

--- PROBLEM STATEMENT ---
A ramp in an integer array nums is a pair (i, j) for which i < j and nums[i] <= nums[j].
The width of such a ramp is j - i. Return the maximum width of any ramp in nums. If there
is no ramp (no valid pair), return 0.
Constraints: 2 <= nums.length <= 5*10^4; 0 <= nums[i] <= 5*10^4.

Example:
  Input:  nums = [6, 0, 8, 2, 1, 5]
  Output: 4
  (The ramp (1, 5): nums[1]=0 <= nums[5]=5, width 5-1 = 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach checks every pair (i, j) with i < j, and whenever nums[i] <= nums[j]
updates the best width j - i. That is two nested loops, O(n^2) time and O(1) space. For
n up to 50,000 this is ~2.5 billion comparisons in the worst case, too slow. We want
to avoid re-examining indices that can never be a better left endpoint.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a useful left endpoint i is only worth keeping if nums[i] is smaller than
every value before it, because any earlier index with a value <= nums[i] would give a
ramp at least as wide. So first build a monotonically DECREASING stack of candidate left
indices by scanning left to right and pushing i only when nums[i] is a new running
minimum. Then scan from the RIGHT; for each j, pop indices off the stack while
nums[stack.top] <= nums[j], updating the max width j - top each pop. Because the stack is
decreasing and we go right-to-left, every popped index is a valid, widest-possible left
match for that j. Time O(n), space O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class MaximumWidthRamp {

    public int maxWidthRamp(int[] nums) {
        int n = nums.length;
        Deque<Integer> stack = new ArrayDeque<>();

        // Phase 1: build a strictly decreasing stack of candidate LEFT indices.
        // Push i only when nums[i] is smaller than the current stack top's value.
        for (int i = 0; i < n; i++) {
            if (stack.isEmpty() || nums[stack.peek()] > nums[i]) {
                stack.push(i);
            }
        }

        int maxWidth = 0;
        // Phase 2: scan from the right; greedily pop matchable left indices.
        for (int j = n - 1; j >= 0; j--) {
            // Top is the smallest-value candidate; if it can pair with j, it gives
            // the widest ramp for this j among remaining candidates, so pop it.
            while (!stack.isEmpty() && nums[stack.peek()] <= nums[j]) {
                maxWidth = Math.max(maxWidth, j - stack.pop());
            }
        }
        return maxWidth;
    }

    public static void main(String[] args) {
        MaximumWidthRamp sol = new MaximumWidthRamp();
        System.out.println(sol.maxWidthRamp(new int[]{6, 0, 8, 2, 1, 5}));      // 4
        System.out.println(sol.maxWidthRamp(new int[]{9, 8, 1, 0, 1, 9, 4, 0, 4, 1})); // 7
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the candidate stack.
   TIPS/GOTCHAS: Pop (don't just peek) on a successful match in phase 2 — a popped left
   index can never give a wider ramp for any smaller j. An O(n log n) sort-by-value
   approach also works but the monotonic-stack solution is cleaner here. */
