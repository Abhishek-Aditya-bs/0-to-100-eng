/*
Problem 09: Number of Music Playlists  [2-D Dynamic Programming | Hard]
LeetCode: 920 - https://leetcode.com/problems/number-of-music-playlists/

--- PROBLEM STATEMENT ---
Your music player has n different songs and you want to listen to goal songs (creating a playlist)
during your trip, subject to:
  - Every one of the n songs is played at least once.
  - A song can be played again only if k OTHER songs have been played in between.
Return the number of possible playlists of length goal, modulo 1e9 + 7.
Constraints: 0 <= k < n <= goal <= 100.

Example:
  Input:  n = 3, goal = 3, k = 1
  Output: 6
  (Every length-3 playlist must use all 3 distinct songs; there are 3! = 6 permutations.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every sequence of length goal over n songs, then filter those that use all n songs and
never repeat a song within k positions. There are n^goal raw sequences, which is exponential and
infeasible even for modest goal. The "k apart" and "all songs used" constraints are validated only
after the fact, wasting enormous effort.

--- OPTIMAL (how I'd explain it in an interview) ---
Define dp[i][j] = number of playlists of length i that use exactly j distinct songs. Building
position i: either play a brand-new song (n - (j-1) choices, coming from dp[i-1][j-1]), or replay an
already-used song. A replay is allowed only if it was NOT among the last k songs, leaving
max(j - k, 0) eligible songs, coming from dp[i-1][j]. So dp[i][j] = dp[i-1][j-1]*(n-j+1) +
dp[i-1][j]*max(j-k,0). Base dp[0][0]=1. The answer is dp[goal][n]. O(goal*n) time.

*/

class NumberOfMusicPlaylists {
    public int numMusicPlaylists(int n, int goal, int k) {
        final int MOD = 1_000_000_007;
        // dp[i][j] = playlists of length i using exactly j distinct songs
        long[][] dp = new long[goal + 1][n + 1];
        dp[0][0] = 1; // empty playlist uses 0 songs: one way
        for (int i = 1; i <= goal; i++) {
            for (int j = 1; j <= n; j++) {
                // case 1: position i is a NEW song -> there were (n - (j-1)) unused songs to pick
                long fromNew = dp[i - 1][j - 1] * (n - j + 1) % MOD;
                // case 2: position i replays an OLD song that's outside the last k -> max(j-k,0) choices
                long fromOld = dp[i - 1][j] * Math.max(j - k, 0) % MOD;
                dp[i][j] = (fromNew + fromOld) % MOD;
            }
        }
        return (int) dp[goal][n];
    }

    public static void main(String[] args) {
        NumberOfMusicPlaylists s = new NumberOfMusicPlaylists();
        System.out.println(s.numMusicPlaylists(3, 3, 1)); // 6
        System.out.println(s.numMusicPlaylists(2, 3, 0)); // 6
        System.out.println(s.numMusicPlaylists(2, 3, 1)); // 2
    }
}

/* COMPLEXITY: Time O(goal * n), Space O(goal * n) (reducible to O(n) with a rolling row).
   TIPS/GOTCHAS: The "k apart" rule shows up as max(j - k, 0) eligible replay songs. When j <= k the
   replay term vanishes. Multiply with longs and MOD each term to avoid overflow. */
