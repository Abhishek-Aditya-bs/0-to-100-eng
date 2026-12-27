/*
Problem 69: Find Polygon With the Largest Perimeter  [Arrays & Hashing | Medium]
LeetCode: 2971 - https://leetcode.com/problems/find-polygon-with-the-largest-perimeter/

--- PROBLEM STATEMENT ---
You are given an array of positive integers nums of length n. A polygon is a closed plane figure
with at least 3 sides. A valid polygon with k sides exists iff its longest side is strictly less
than the sum of the other k-1 sides. Conversely, given >= 3 numbers where the largest is < the sum
of the rest, a polygon always exists. Return the LARGEST possible PERIMETER of a polygon whose
sides are formed from nums, or -1 if it is impossible.
Constraints: 3 <= n <= 10^5; 1 <= nums[i] <= 10^9.

Worked example:
    Input:  nums = [5,5,5]
    Output: 15  (5 < 5+5, valid triangle, perimeter 15)
    Input:  nums = [1,12,1,2,5,50,3]  -> 12 (sides 1,1,2,3,5 sum 12 > side 5; 50 and 12 too large)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every subset of size >= 3, check the polygon inequality (max side < sum of the rest), and
track the largest valid perimeter. The number of subsets is exponential (2^n), so this is hopeless
for n up to 10^5. We need a structural observation about which sides to keep.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort ascending and use prefix sums. For each candidate longest side nums[i] (i >= 2), the best
companions are ALL smaller elements, whose sum is the prefix sum up to i-1. If that prefix sum >
nums[i], then nums[0..i] form a valid polygon with perimeter prefix[i-1] + nums[i]. Scanning from
the largest i downward, the first valid one gives the maximum perimeter. One pass after sorting.
*/

import java.util.Arrays;

class FindPolygonWithTheLargestPerimeter {

    public long largestPerimeter(int[] nums) {
        Arrays.sort(nums);              // ascending so we can use running prefix sums
        long prefix = 0;                // sum of all elements strictly before i
        long best = -1;

        for (int i = 0; i < nums.length; i++) {
            // treat nums[i] as the longest side; the others sum to prefix
            // need at least 3 sides (i >= 2) and longest < sum of the rest
            if (i >= 2 && prefix > nums[i]) {
                best = prefix + nums[i]; // valid polygon; larger i -> larger perimeter
            }
            prefix += nums[i];          // include nums[i] for the next iteration
        }
        return best;
    }

    public static void main(String[] args) {
        FindPolygonWithTheLargestPerimeter s = new FindPolygonWithTheLargestPerimeter();
        System.out.println(s.largestPerimeter(new int[]{5, 5, 5}));            // 15
        System.out.println(s.largestPerimeter(new int[]{1, 12, 1, 2, 5, 50, 3})); // 12
        System.out.println(s.largestPerimeter(new int[]{5, 5, 50}));          // -1
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(1) extra.
   TIPS/GOTCHAS: Use long for the perimeter/prefix (sum of 1e5 values up to 1e9 overflows int).
   Keep scanning so the LAST valid i wins (largest perimeter); a valid one with a bigger longest
   side always yields a bigger perimeter. */
