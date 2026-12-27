/*
Problem 03: Stickers to Spell Word  [1-D Dynamic Programming | Hard]
LeetCode: 691 - https://leetcode.com/problems/stickers-to-spell-word/

--- PROBLEM STATEMENT ---
You have n different types of stickers, each an infinite supply. Each sticker is a lowercase
string and you may cut individual letters out of it to spell out a target string. Return the
minimum number of stickers needed to spell target; if impossible, return -1. You may use each
sticker type any number of times and may rearrange letters.

Constraints:
  - n == stickers.length, 1 <= n <= 50
  - 1 <= stickers[i].length <= 10
  - 1 <= target.length <= 15
  - All strings are lowercase English letters.

Example:
  Input: stickers = ["with","example","science"], target = "thehat"
  Output: 3
  (Use "with","with","example": cut t,h,t,h,e,a -> spells "thehat".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to recursively try, at each step, applying every sticker and removing the
letters it can cover from the remaining target, recursing on what's left until target is empty.
Without memoization the branching factor is n per level and the recursion can be exponential in
target length, so it blows up. Since target is only length 15, the real waste is recomputing
the same leftover-letter combinations repeatedly across different sticker orderings.

--- OPTIMAL (how I'd explain it in an interview) ---
Because target is at most 15 characters, represent the remaining set of needed letters as a
bitmask over target's positions (2^15 states). dp[mask] = min stickers to cover exactly those
positions. For a state, fix the first uncovered target character so we always make progress, and
only try stickers that contain that character; greedily consume each sticker's letters against
the still-needed positions to compute the next mask. Memoize over the 2^len masks; each
transition scans n stickers, giving O(2^len * n * len) which is fast for these bounds.
*/

import java.util.Arrays;

class StickersToSpellWord {
    public int minStickers(String[] stickers, String target) {
        int n = target.length();
        int full = 1 << n;
        int[] dp = new int[full];
        Arrays.fill(dp, -1);
        dp[0] = 0; // empty remaining set needs 0 stickers

        // Precompute letter counts for each sticker.
        int[][] stickerCnt = new int[stickers.length][26];
        for (int i = 0; i < stickers.length; i++)
            for (char c : stickers[i].toCharArray())
                stickerCnt[i][c - 'a']++;

        for (int mask = 0; mask < full; mask++) {
            if (dp[mask] == -1) continue; // unreachable state
            // Find the first target index still NOT covered to force progress (prunes symmetry).
            int first = -1;
            for (int i = 0; i < n; i++)
                if ((mask & (1 << i)) == 0) { first = i; break; }
            if (first == -1) continue; // mask already complete

            for (int[] cnt : stickerCnt) {
                if (cnt[target.charAt(first) - 'a'] == 0) continue; // must help the first gap
                int[] avail = cnt.clone();
                int next = mask;
                // Greedily assign this sticker's letters to uncovered target positions.
                for (int i = first; i < n; i++) {
                    if ((next & (1 << i)) != 0) continue; // already covered
                    int c = target.charAt(i) - 'a';
                    if (avail[c] > 0) { avail[c]--; next |= (1 << i); }
                }
                int cand = dp[mask] + 1;
                if (dp[next] == -1 || cand < dp[next]) dp[next] = cand;
            }
        }
        return dp[full - 1];
    }

    public static void main(String[] args) {
        StickersToSpellWord s = new StickersToSpellWord();
        System.out.println(s.minStickers(new String[]{"with","example","science"}, "thehat")); // 3
        System.out.println(s.minStickers(new String[]{"notice","possible"}, "basicbasic"));    // -1
    }
}

/* COMPLEXITY: Time O(2^t * n * t) with t=target length (<=15), n stickers. Space O(2^t).
   TIPS/GOTCHAS: bit i set = target position i is ALREADY satisfied. Forcing each sticker to
   cover the first unsatisfied char avoids exploring redundant orderings. Return -1 if dp[full-1]
   stays unreachable. */
