/*
Problem 20: Minimum Difference Between Largest and Smallest Value in Three Moves  [Greedy | Medium]
LeetCode: 1509 - https://leetcode.com/problems/minimum-difference-between-largest-and-smallest-value-in-three-moves/

--- PROBLEM STATEMENT ---
You are given an integer array nums. In one move you can change the value of any single element of nums
to any value you want. Return the minimum possible difference between the largest and smallest values of
nums after performing at most three moves.
Constraints: 1 <= nums.length <= 10^5, -10^9 <= nums[i] <= 10^9.
Example: Input nums = [5,3,2,4]  Output: 0  (with 3 moves, set three elements equal to the fourth).
Example: Input nums = [1,5,0,10,14]  Output: 1  (remove the 3 most extreme values; range of the rest is 1).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since a move can set an element to anything, an optimal move effectively neutralizes one of the current
extreme values (pulling it inward). Brute force would try all combinations of which up-to-3 elements to
change and to what values, then recompute the min/max range each time. The choice space of values is
unbounded and combinations are large, so this is impractical without the key structural insight below.

--- OPTIMAL (how I'd explain it in an interview) ---
Changing an element optimally amounts to discarding one extreme (smallest or largest) and "merging" it
into the surviving range. With 3 moves we delete 3 of the most extreme entries, choosing how many to cut
from the low end vs the high end. After sorting, the answer is the minimum over k in {0,1,2,3} of
(the (n-1-(3-k))th smallest) - (the kth smallest): i.e. drop k from the bottom and 3-k from the top, take
the range of what remains. If n <= 4 the answer is 0 (we can flatten everything). Sorting dominates.
Time O(n log n), space O(1) extra (or O(n) for the sort).
*/

import java.util.Arrays;

class MinimumDifferenceBetweenLargestAndSmallestValueInThreeMoves {
    public int minDifference(int[] nums) {
        int n = nums.length;
        if (n <= 4) return 0; // with <=4 elements and 3 moves, all but one can be made equal -> range 0

        Arrays.sort(nums); // only the four smallest and four largest matter
        int best = Integer.MAX_VALUE;
        // remove k smallest and (3-k) largest; compare the resulting endpoints
        for (int k = 0; k <= 3; k++) {
            int low = nums[k];                 // smallest remaining after dropping k from the bottom
            int high = nums[n - 1 - (3 - k)];  // largest remaining after dropping 3-k from the top
            best = Math.min(best, high - low);
        }
        return best;
    }

    public static void main(String[] args) {
        MinimumDifferenceBetweenLargestAndSmallestValueInThreeMoves s =
                new MinimumDifferenceBetweenLargestAndSmallestValueInThreeMoves();
        System.out.println(s.minDifference(new int[]{5, 3, 2, 4}));          // 0
        System.out.println(s.minDifference(new int[]{1, 5, 0, 10, 14}));     // 1
        System.out.println(s.minDifference(new int[]{1, 5, 6, 14, 15}));     // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(1) extra.
   TIPS/GOTCHAS: Only the 4 smallest and 4 largest can ever be endpoints; the four k-splits cover all cases.
   Handle n <= 4 up front (answer 0). A change neutralizes one extreme, so effectively we drop 3 extremes. */
