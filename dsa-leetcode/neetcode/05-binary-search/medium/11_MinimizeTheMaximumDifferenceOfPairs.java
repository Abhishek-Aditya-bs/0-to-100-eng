/*
Problem 11: Minimize the Maximum Difference of Pairs  [Binary Search | Medium]
LeetCode: 2616 - https://leetcode.com/problems/minimize-the-maximum-difference-of-pairs/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums and an integer p. Find p pairs of indices
such that the maximum difference amongst all the pairs is minimized. Also, ensure no index
appears in more than one pair.
The difference of a pair (i, j) is |nums[i] - nums[j]|, where 0 <= i < j < nums.length.
Return the minimum maximum difference among all p pairs. We pick exactly p pairs (disjoint
indices). If p == 0, return 0.
Constraints: 1 <= nums.length <= 1e5, 0 <= nums[i] <= 1e9, 0 <= p <= nums.length/2.

Example:
  Input: nums = [10,1,2,7,1,3], p = 2
  Output: 1
  Explanation: After sorting [1,1,2,3,7,10], pick pairs (1,1) diff 0 and (2,3) diff 1.
               The maximum diff is 1, which is the minimum achievable.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every possible threshold for the maximum allowed difference and, for
each, check whether we can form p disjoint pairs. Generating all subsets of pairs is
exponential. Even just enumerating all candidate differences explicitly (every |nums[i]-nums[j]|)
is O(n^2) candidates, and for each we greedily count pairs in O(n), giving O(n^2) or worse. That
is too slow for n = 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
The answer (the max difference) is monotonic: if we can form p pairs with max diff <= X, we can
also do it for any value > X. So binary search on the answer X over the value range [0, max-min].
First sort nums; then for a given X, greedily scan: whenever two adjacent elements differ by <= X,
pair them and skip both (taking adjacent pairs after sorting is provably optimal). Count how many
pairs we can form; if count >= p, X is feasible, shrink the upper bound, else raise the lower bound.
This gives O(n log n + n log(maxVal)).
*/

import java.util.Arrays;

class MinimizeTheMaximumDifferenceOfPairs {

    public int minimizeMax(int[] nums, int p) {
        if (p == 0) return 0;                 // no pairs needed
        Arrays.sort(nums);                    // adjacent pairing is optimal once sorted
        int n = nums.length;
        int lo = 0;                           // smallest possible max-diff
        int hi = nums[n - 1] - nums[0];       // largest possible max-diff
        while (lo < hi) {                     // binary search on the answer
            int mid = lo + (hi - lo) / 2;     // candidate max-diff threshold
            if (canForm(nums, p, mid)) {      // feasible? try to do better (smaller)
                hi = mid;
            } else {
                lo = mid + 1;                 // need a larger threshold
            }
        }
        return lo;                            // minimal feasible threshold
    }

    // Greedy: count disjoint adjacent pairs whose diff <= limit
    private boolean canForm(int[] nums, int p, int limit) {
        int count = 0;
        int i = 0;
        while (i < nums.length - 1) {
            if (nums[i + 1] - nums[i] <= limit) {  // can pair these two
                count++;
                i += 2;                            // consume both indices
            } else {
                i += 1;                            // skip one and try next
            }
            if (count >= p) return true;           // early exit once enough pairs
        }
        return count >= p;
    }

    public static void main(String[] args) {
        MinimizeTheMaximumDifferenceOfPairs s = new MinimizeTheMaximumDifferenceOfPairs();
        System.out.println(s.minimizeMax(new int[]{10, 1, 2, 7, 1, 3}, 2)); // 1
        System.out.println(s.minimizeMax(new int[]{4, 2, 1, 2}, 1));        // 0
    }
}

/* COMPLEXITY: Time O(n log n + n log(maxVal)), Space O(1) extra (in-place sort).
   TIPS/GOTCHAS: Handle p == 0 separately. After sorting, greedily pairing adjacent
   elements is optimal — never skip a valid adjacent pair hoping for a better one. */
