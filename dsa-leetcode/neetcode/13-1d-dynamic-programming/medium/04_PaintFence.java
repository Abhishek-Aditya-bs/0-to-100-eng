/*
Problem 04: Paint Fence  [1-D Dynamic Programming | Medium]
LeetCode: 276 - https://leetcode.com/problems/paint-fence/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are painting a fence of n posts using k different colors. You must paint all posts
such that NO MORE THAN TWO ADJACENT posts have the same color (i.e., three in a row of
the same color is forbidden). Return the number of distinct ways you can paint the fence.
Constraints: 1 <= n <= 50; 1 <= k <= 10^5; the answer fits in a 32-bit integer.

Example:
  Input:  n = 3, k = 2
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates all k^n colorings of the posts and counts those where no
three consecutive posts share a color. That's exponential O(k^n) time, completely
infeasible. Even a recursive version that prunes invalid prefixes still branches heavily,
so we need a counting DP instead of generation.

--- OPTIMAL (how I'd explain it in an interview) ---
Track two quantities as we add posts: "same" = ways where the last two posts are the same
color, and "diff" = ways where the last two differ. Transitions: a new "same" can only
follow a previous "diff" (so newSame = diff), because two-in-a-row is allowed but a third
same would break the rule. A new "diff" can follow either state, choosing any of the other
(k-1) colors: newDiff = (same + diff) * (k-1). Base cases: with 1 post total = k; with 2
posts same = k, diff = k*(k-1). Answer = same + diff, in O(n) time / O(1) space.
*/

class PaintFence {

    public int numWays(int n, int k) {
        if (n == 0) return 0;
        if (n == 1) return k;
        // After 2 posts:
        long same = k;            // both posts same color: k ways
        long diff = (long) k * (k - 1); // posts differ: k * (k-1)
        for (int i = 3; i <= n; i++) {
            long prevSame = same;
            long prevDiff = diff;
            // New post equal to previous -> previous pair must have been "diff"
            same = prevDiff;
            // New post differs -> any of (k-1) colors, from either prior state
            diff = (prevSame + prevDiff) * (k - 1);
        }
        return (int) (same + diff);
    }

    public static void main(String[] args) {
        PaintFence s = new PaintFence();
        System.out.println(s.numWays(3, 2)); // 6
        System.out.println(s.numWays(7, 2)); // 42
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Use long for intermediate products (k can be up to 1e5). The crucial
   constraint is "no THREE in a row", which is exactly why newSame = previous diff only. */
