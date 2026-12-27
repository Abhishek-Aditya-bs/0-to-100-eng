/*
Problem 13: Jump Game II  [Greedy | Medium]
LeetCode: 45 - https://leetcode.com/problems/jump-game-ii/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums of length n. You start at nums[0]. Each nums[i] is the maximum
jump length from index i (you can reach any index in [i+1, i+nums[i]]). The test cases guarantee you
can always reach nums[n-1]. Return the minimum number of jumps to reach the last index.
Constraints: 1 <= nums.length <= 10^4, 0 <= nums[i] <= 1000.
Example: Input nums = [2,3,1,1,4]  Output: 2  (jump 1 step to index 1, then 3 steps to the last index).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Dynamic programming where dp[i] is the minimum jumps to reach index i. Initialize dp[0]=0 and for each
i, relax all positions j it can jump to (j in [i+1, i+nums[i]]) with dp[j] = min(dp[j], dp[i]+1).
That is O(n^2) time because each index may scan up to n targets, and O(n) space for the dp array.
It works but is too slow when n is large and jumps are wide.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy BFS-by-levels in one pass. Think of jumps as BFS levels: with `jumps` jumps you can reach every
index up to `curEnd`; while scanning that level keep extending `farthest` = max(i + nums[i]). When the
scan pointer reaches curEnd, we have exhausted the current level, so increment jumps and set
curEnd = farthest (the boundary of the next level). We stop before the last index so we never count an
unnecessary extra jump. Time O(n), space O(1).
*/

class JumpGameII {
    public int jump(int[] nums) {
        int jumps = 0;       // number of jumps taken so far
        int curEnd = 0;      // farthest index reachable with the current number of jumps
        int farthest = 0;    // farthest index reachable if we take one more jump
        // stop at n-2: once we touch the last index we are done; reaching curEnd at n-1 needs no extra jump
        for (int i = 0; i < nums.length - 1; i++) {
            farthest = Math.max(farthest, i + nums[i]); // best we could do from indices in this level
            if (i == curEnd) {        // consumed the whole current jump level
                jumps++;              // commit to one more jump
                curEnd = farthest;    // its reach becomes the new boundary
            }
        }
        return jumps;
    }

    public static void main(String[] args) {
        JumpGameII s = new JumpGameII();
        System.out.println(s.jump(new int[]{2, 3, 1, 1, 4})); // 2
        System.out.println(s.jump(new int[]{2, 3, 0, 1, 4})); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Loop to n-2 (not n-1) to avoid an off-by-one extra jump. Single element -> 0 jumps. */
