/*
Problem 01: Trapping Rain Water  [Two Pointers | Hard]
LeetCode: 42 - https://leetcode.com/problems/trapping-rain-water/

--- PROBLEM STATEMENT ---
Given n non-negative integers representing an elevation map where the width of each
bar is 1, compute how much water it can trap after raining.

Constraints:
  - n == height.length, 1 <= n <= 2 * 10^4
  - 0 <= height[i] <= 10^5

Worked Example:
  Input:  height = [0,1,0,2,1,0,1,3,2,1,2,1]
  Output: 6
  Explanation: The bars form valleys; water settles in the dips. The total trapped
  volume above the bars is 6 units.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each index i, the water it can hold equals min(maxLeft, maxRight) - height[i],
where maxLeft is the tallest bar at or to the left of i and maxRight is the tallest
bar at or to the right. The naive way is, for every index, scan left to find maxLeft
and scan right to find maxRight, then sum the positive contributions. That is O(n^2)
time because of the two inner scans per element, with O(1) extra space. We can improve
to O(n) time / O(n) space by precomputing prefix-max and suffix-max arrays once.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers, left and right, plus running leftMax and rightMax. The key insight:
the water above any index is bounded by the smaller of the two side maxima, so we can
safely process whichever current bar is shorter. If height[left] <= height[right], the
left side is guaranteed to have a wall (rightMax) at least as tall on the right, so the
water at left is leftMax - height[left]; advance left. Otherwise mirror on the right.
Each pointer moves once, giving O(n) time and O(1) space.
*/

class TrappingRainWater {

    public int trap(int[] height) {
        if (height == null || height.length == 0) return 0;

        int left = 0, right = height.length - 1; // two pointers from both ends
        int leftMax = 0, rightMax = 0;            // tallest wall seen so far on each side
        int water = 0;

        while (left < right) {
            // The smaller side's max is the binding constraint for trapped water.
            if (height[left] <= height[right]) {
                // Left bar is the limiting wall. Either it raises leftMax or traps water.
                if (height[left] >= leftMax) {
                    leftMax = height[left];        // new tallest left wall, no water here
                } else {
                    water += leftMax - height[left]; // trapped against the taller left wall
                }
                left++;                            // advance the limiting (left) pointer
            } else {
                // Mirror logic on the right side.
                if (height[right] >= rightMax) {
                    rightMax = height[right];
                } else {
                    water += rightMax - height[right];
                }
                right--;
            }
        }
        return water;
    }

    public static void main(String[] args) {
        TrappingRainWater sol = new TrappingRainWater();

        int[] t1 = {0, 1, 0, 2, 1, 0, 1, 3, 2, 1, 2, 1};
        System.out.println("Test 1 -> " + sol.trap(t1) + " (expected 6)");

        int[] t2 = {4, 2, 0, 3, 2, 5};
        System.out.println("Test 2 -> " + sol.trap(t2) + " (expected 9)");
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Advance the pointer on the side with the SMALLER max first, then update
   that side's max before adding water - this guarantees the contribution is never negative. */
