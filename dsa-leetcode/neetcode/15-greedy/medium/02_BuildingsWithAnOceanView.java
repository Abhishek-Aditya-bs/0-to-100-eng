/*
Problem 02: Buildings With an Ocean View  [Greedy | Medium]
LeetCode: 1762 - https://leetcode.com/problems/buildings-with-an-ocean-view/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There are n buildings in a line. heights[i] is the height of the i-th building. The ocean is
to the RIGHT of the buildings. A building has an ocean view if every building to its right is
STRICTLY shorter (equal height blocks the view). Return the indices (0-indexed) of buildings
that have an ocean view, sorted in increasing order.
Constraints: 1 <= heights.length <= 10^5, 1 <= heights[i] <= 10^9.
Example:
  Input:  heights = [4,2,3,1]
  Output: [0,2,3]   (building 1 is blocked by building 2 which is taller)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each building i, scan all buildings to its right and check whether all are strictly
shorter; if so, i has an ocean view. This double loop is O(n^2) time and O(1) extra space
(besides output). For n up to 10^5 the quadratic comparisons become too slow in the worst
case (a sorted-descending array).

--- OPTIMAL (how I'd explain it in an interview) ---
A building sees the ocean iff it is taller than the maximum height seen anywhere to its
right. So traverse from RIGHT to LEFT keeping a running maxRight. If heights[i] > maxRight,
building i has a view; record it and update maxRight = heights[i]. This visits each building
once, O(n). Because we walked right-to-left, indices are collected in decreasing order, so
reverse them at the end to return increasing order.
*/

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class BuildingsWithAnOceanView {

    public int[] findBuildings(int[] heights) {
        int n = heights.length;
        List<Integer> res = new ArrayList<>();
        int maxRight = 0; // tallest building seen to the right (heights are >= 1)
        // Walk right to left; a building with an ocean view must beat everything to its right.
        for (int i = n - 1; i >= 0; i--) {
            if (heights[i] > maxRight) {
                res.add(i);              // strictly taller than all on its right -> has view
                maxRight = heights[i];   // update the running max
            }
        }
        Collections.reverse(res);        // indices were collected high->low; want increasing
        int[] ans = new int[res.size()];
        for (int i = 0; i < ans.length; i++) ans[i] = res.get(i);
        return ans;
    }

    public static void main(String[] args) {
        BuildingsWithAnOceanView sol = new BuildingsWithAnOceanView();
        System.out.println(java.util.Arrays.toString(sol.findBuildings(new int[]{4, 2, 3, 1}))); // [0, 2, 3]
        System.out.println(java.util.Arrays.toString(sol.findBuildings(new int[]{4, 3, 2, 1}))); // [0, 1, 2, 3]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (excluding the output list).
   TIPS/GOTCHAS: "Strictly shorter" -> use > not >=; equal heights block the view.
   The rightmost building always has a view. */
