/*
Problem 09: Container With Most Water  [Two Pointers | Medium]
LeetCode: 11 - https://leetcode.com/problems/container-with-most-water/

--- PROBLEM STATEMENT ---
Given an integer array height of length n, where height[i] is the height of a vertical
line at position i, find two lines that together with the x-axis form a container that
holds the most water. Return the maximum area. You may not slant the container.
Area between lines i and j = (j - i) * min(height[i], height[j]).

Constraints:
  2 <= n <= 10^5
  0 <= height[i] <= 10^4

Example:
  Input:  height = [1,8,6,2,5,4,8,3,7]
  Output: 49  (lines at index 1 and 8: min(8,7) * (8-1) = 7*7)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every pair of lines (i, j), compute the area (j - i) * min(height[i], height[j]),
and track the maximum. That is O(n^2) time and O(1) space. Correct, but the quadratic
pass is too slow for n up to 10^5 and recomputes overlapping work.

--- OPTIMAL (how I'd explain it in an interview) ---
Start with the widest container: pointers at both ends. The area is bounded by the
SHORTER line, so moving the taller pointer inward can never help - it only shrinks the
width while the limiting height stays the same or drops. Therefore always move the
pointer at the shorter line inward, hoping for a taller line to offset the lost width.
Track the max area along the way. This is a single O(n) pass with O(1) space.
*/

class ContainerWithMostWater {

    public int maxArea(int[] height) {
        int lo = 0, hi = height.length - 1; // widest container first
        int best = 0;
        while (lo < hi) {
            int h = Math.min(height[lo], height[hi]); // water level is the shorter wall
            int area = h * (hi - lo);
            best = Math.max(best, area);
            // move the shorter wall inward - the only move that can possibly improve area
            if (height[lo] < height[hi]) {
                lo++;
            } else {
                hi--;
            }
        }
        return best;
    }

    public static void main(String[] args) {
        ContainerWithMostWater sol = new ContainerWithMostWater();
        System.out.println(sol.maxArea(new int[]{1, 8, 6, 2, 5, 4, 8, 3, 7})); // 49
        System.out.println(sol.maxArea(new int[]{1, 1}));                       // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Always move the pointer at the SHORTER line; moving the taller one can
   never increase area. Area is limited by the min of the two heights, not the sum. */
