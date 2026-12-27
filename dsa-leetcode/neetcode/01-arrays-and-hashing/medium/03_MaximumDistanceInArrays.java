/*
Problem 03: Maximum Distance in Arrays  [Arrays & Hashing | Medium]
LeetCode: 624 - https://leetcode.com/problems/maximum-distance-in-arrays/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given m arrays, where each array is sorted in ascending order. Pick two integers
from two DIFFERENT arrays (one integer from each) and compute the absolute difference of
the two integers; this is the "distance". Return the maximum possible distance.

Constraints: m == arrays.length; 2 <= m <= 1e5; 1 <= arrays[i].length <= 500;
each arrays[i] is sorted ascending; -1e4 <= arrays[i][j] <= 1e4.

Example:
  Input:  arrays = [[1,2,3],[4,5],[1,2,3]]
  Output: 4
  Explanation: Take 1 from the first array and 5 from the second -> |1-5| = 4.
               (Must use two different arrays, so we cannot use 1 and 3 from the same one.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is to consider every pair of arrays, and for each pair take the min of
one and the max of the other (since each array is sorted these are the endpoints). That is
O(m^2) pairs. With many arrays this is too slow, and it does redundant work because each
array only contributes its min and its max to any answer.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: only the global smallest min and global largest max matter, but they must
come from different arrays. I sweep arrays left to right keeping the running min and max
seen SO FAR (from earlier arrays). For each new array, the best distance using it with some
earlier array is max(curMax - thisMin, thisMax - curMin). Then I fold this array's endpoints
into the running min/max. This single pass guarantees the two values are from different
arrays. O(m) time, O(1) space.
*/

class MaximumDistanceInArrays {

    static int maxDistance(int[][] arrays) {
        // Seed running min/max with the first array (each row sorted ascending).
        int curMin = arrays[0][0];
        int curMax = arrays[0][arrays[0].length - 1];
        int best = 0;

        for (int i = 1; i < arrays.length; i++) {
            int lo = arrays[i][0];                       // this array's min
            int hi = arrays[i][arrays[i].length - 1];    // this array's max
            // Pair this array against everything seen before (guaranteed different arrays).
            best = Math.max(best, Math.abs(hi - curMin));
            best = Math.max(best, Math.abs(curMax - lo));
            // Fold this array into the running extremes.
            curMin = Math.min(curMin, lo);
            curMax = Math.max(curMax, hi);
        }
        return best;
    }

    public static void main(String[] args) {
        int[][] a = {{1,2,3},{4,5},{1,2,3}};
        System.out.println(maxDistance(a)); // 4
        int[][] b = {{1},{1}};
        System.out.println(maxDistance(b)); // 0
    }
}

/* COMPLEXITY: Time O(m), Space O(1).
   TIPS/GOTCHAS: The two picked numbers must be from DIFFERENT arrays; comparing each array
   only against PRIOR running min/max enforces that automatically. */
