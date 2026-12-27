/*
Problem 22: Sort Transformed Array  [Two Pointers | Medium]
LeetCode: 360 - https://leetcode.com/problems/sort-transformed-array/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a sorted integer array nums and three integers a, b, c, apply the quadratic
function f(x) = a*x^2 + b*x + c to each element nums[i], and return the resulting
values in sorted (ascending) order.

Key constraints: 1 <= nums.length <= 200; -100 <= nums[i], a, b, c <= 100;
nums is sorted in ascending order. Follow-up: do it in O(n) time.

Worked example:
  Input:  nums = [-4,-2,2,4], a = 1, b = 3, c = 5
  f(-4)=16-12+5=9, f(-2)=4-6+5=3, f(2)=4+6+5=15, f(4)=16+12+5=33.
  Sorted Output: [3, 9, 15, 33]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Apply f(x) to every element to get a new array, then sort it with a comparison sort.
That is O(n log n) time and O(n) space. It is trivially correct and ignores the fact
that the input is already sorted, leaving the O(n) follow-up unmet.

--- OPTIMAL (how I'd explain it in an interview) ---
A quadratic is a parabola: f is monotonic on each side of its vertex. Because nums is
already sorted, the transformed extreme values live at the two ENDS of the array, not
the middle. Use two pointers left and right and fill the answer from the appropriate end:
if a >= 0 (upward parabola) the largest values are at the ends, so fill the answer from
the back, taking whichever endpoint transforms larger. If a < 0 (downward parabola) the
smallest values are at the ends, so fill from the front, taking the smaller endpoint.
The a == 0 (linear) case folds naturally into a >= 0 since f is monotonic. This is O(n).
*/

import java.util.Arrays;

class SortTransformedArray {

    public int[] sortTransformedArray(int[] nums, int a, int b, int c) {
        int n = nums.length;
        int[] res = new int[n];
        int left = 0, right = n - 1;
        // For a >= 0 (or linear) the largest transformed values sit at the ends -> fill
        // from the back. For a < 0 the smallest values sit at the ends -> fill from front.
        int idx = (a >= 0) ? n - 1 : 0;

        while (left <= right) {
            int fLeft = f(nums[left], a, b, c);
            int fRight = f(nums[right], a, b, c);

            if (a >= 0) {
                // place the larger endpoint at the back
                if (fLeft >= fRight) {
                    res[idx--] = fLeft;
                    left++;
                } else {
                    res[idx--] = fRight;
                    right--;
                }
            } else {
                // a < 0: place the smaller endpoint at the front
                if (fLeft <= fRight) {
                    res[idx++] = fLeft;
                    left++;
                } else {
                    res[idx++] = fRight;
                    right--;
                }
            }
        }
        return res;
    }

    // f(x) = a*x^2 + b*x + c
    private int f(int x, int a, int b, int c) {
        return a * x * x + b * x + c;
    }

    public static void main(String[] args) {
        SortTransformedArray sol = new SortTransformedArray();

        // Example 1 -> [3, 9, 15, 33]
        System.out.println("Test 1: " +
                Arrays.toString(sol.sortTransformedArray(new int[]{-4, -2, 2, 4}, 1, 3, 5)));

        // Example 2 -> [-23, -5, 1, 7]
        System.out.println("Test 2: " +
                Arrays.toString(sol.sortTransformedArray(new int[]{-4, -2, 2, 4}, -1, 3, 5)));
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output (O(1) extra).
   TIPS/GOTCHAS: Treat a == 0 (linear) together with a > 0. Fill from the BACK when a>=0,
   from the FRONT when a<0 — getting the fill direction backwards is the classic bug. */
