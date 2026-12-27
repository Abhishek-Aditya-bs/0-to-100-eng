/*
Problem 14: Jump Game VII  [Greedy | Medium]
LeetCode: 1871 - https://leetcode.com/problems/jump-game-vii/

--- PROBLEM STATEMENT ---
You are given a 0-indexed binary string s and two integers minJump and maxJump. You start at index 0,
which is guaranteed to be '0'. From index i you may move to index j if
i + minJump <= j <= min(i + maxJump, s.length - 1) AND s[j] == '0'.
Return true if you can reach index s.length - 1, otherwise false.
Constraints: 2 <= s.length <= 10^5, 1 <= minJump <= maxJump < s.length, s[0] == '0'.
Example: Input s = "011010", minJump = 2, maxJump = 3  Output: true  (0 -> 3 -> 5).
Counterexample: s = "01101110", minJump = 2, maxJump = 3 -> false.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
DP/BFS where reachable[i] is true if index i can be reached. For each reachable index i, scan all j in
[i+minJump, i+maxJump] and mark every '0' as reachable, then process those. In the worst case (all
zeros and a wide jump window) every index scans an O(n)-wide window, giving O(n^2) time and O(n) space,
which TLEs for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Sliding-window prefix sum over the reachable flags. dp[i] is reachable iff s[i]=='0' AND at least one
reachable index exists in the window [i-maxJump, i-minJump]. Maintain a running count `pre` of reachable
indices inside that window: when i >= minJump, add dp[i-minJump] into the window; when i > maxJump,
remove dp[i-maxJump-1] from it. Then dp[i] is true when s[i]=='0' and pre > 0. Each index is added/removed
once, so it is a single linear pass. Time O(n), space O(n) for the dp array.
*/

class JumpGameVII {
    public boolean canReach(String s, int minJump, int maxJump) {
        int n = s.length();
        boolean[] dp = new boolean[n];
        dp[0] = true;          // we always start at index 0 (a '0')
        int pre = 0;           // count of reachable indices currently inside the sliding window
        for (int i = 1; i < n; i++) {
            // window for i is [i-maxJump, i-minJump]; slide its right edge in as i grows
            if (i >= minJump) pre += dp[i - minJump] ? 1 : 0;
            // slide its left edge out once it falls behind i-maxJump
            if (i > maxJump) pre -= dp[i - maxJump - 1] ? 1 : 0;
            // i is reachable iff it is a '0' and some reachable index sits in the window
            dp[i] = s.charAt(i) == '0' && pre > 0;
        }
        return dp[n - 1];
    }

    public static void main(String[] args) {
        JumpGameVII s = new JumpGameVII();
        System.out.println(s.canReach("011010", 2, 3));   // true
        System.out.println(s.canReach("01101110", 2, 3)); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: The window lags by minJump on entry and maxJump+1 on exit; mind the index bounds.
   pre counts reachable flags, not raw indices, so unreachable '0's never contribute. */
