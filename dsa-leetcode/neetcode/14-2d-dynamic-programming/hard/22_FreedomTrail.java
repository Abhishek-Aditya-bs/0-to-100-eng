/*
 * Problem 22: Freedom Trail  [2-D Dynamic Programming | Hard]
 * LeetCode: 514 - https://leetcode.com/problems/freedom-trail/
 *
 * --- PROBLEM STATEMENT ---
 * A circular dial (the "Freedom Trail Ring") has characters engraved on it given
 * by the string `ring`. Initially ring[0] is aligned at the 12:00 position. To spell
 * the string `key`, for each character key[i] you must rotate the ring (clockwise or
 * anticlockwise, each single-step rotation = 1 step) so a matching character is at
 * 12:00, then press the center button (= 1 additional step). Return the minimum total
 * number of steps to spell the whole key.
 * Constraints: 1 <= ring.length, key.length <= 100; both contain only lowercase
 *              letters; key is always spellable from ring (duplicates allowed).
 * Example:
 *   Input:  ring = "godding", key = "gd"
 *   Output: 4   ('g' already at 12:00 -> 1 press; rotate 2 steps to 'd' -> +2 +1 press)
 *
 * --- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
 * Plain recursion: from the current ring index, to spell key[i] I try EVERY occurrence
 * of key[i] in the ring, compute the rotation cost to each (the cheaper of clockwise vs
 * anticlockwise on the circle), add 1 for the press, and recurse on the next key char.
 * Without memoization the branching explodes exponentially. The state is small though
 * (current ring position, current key index), so naive recursion repeats subproblems
 * heavily -> exponential time in the worst case.
 *
 * --- OPTIMAL (how I'd explain it in an interview) ---
 * Memoize on (ring index, key index). I precompute, for each character, the list of
 * ring positions where it appears. dp[p][i] = min steps to finish key[i..] given the
 * dial currently shows ring[p] at 12:00. For each candidate position q holding key[i]
 * I add min(clockwise, anticlockwise) rotation cost = min(d, n - d) where d is the
 * absolute index difference, plus 1 for the press, plus dp[q][i+1]. I iterate key from
 * back to front (bottom-up) so each state is solved once. This is O(n^2 * m) where
 * n = ring length and m = key length.
 */

import java.util.ArrayList;
import java.util.List;

class FreedomTrail {

    public int findRotateSteps(String ring, String key) {
        int n = ring.length();
        int m = key.length();

        // Positions of each letter on the ring, so we only try valid landing spots.
        List<List<Integer>> pos = new ArrayList<>();
        for (int c = 0; c < 26; c++) pos.add(new ArrayList<>());
        for (int i = 0; i < n; i++) pos.get(ring.charAt(i) - 'a').add(i);

        // dp[p] = min steps to spell the remaining key when ring[p] is at 12:00.
        // We sweep key from last char to first, reusing a 1-D rolling array.
        int[] dp = new int[n]; // after processing all of key -> 0 steps remaining

        for (int i = m - 1; i >= 0; i--) {
            int[] next = new int[n];
            java.util.Arrays.fill(next, Integer.MAX_VALUE);
            List<Integer> targets = pos.get(key.charAt(i) - 'a');
            for (int p = 0; p < n; p++) {
                // From current alignment p, choose the best landing position q
                // that holds key[i].
                for (int q : targets) {
                    int d = Math.abs(p - q);
                    int rotate = Math.min(d, n - d); // circular: go the short way
                    int cost = rotate + 1 + dp[q];   // +1 for pressing the button
                    if (cost < next[p]) next[p] = cost;
                }
            }
            dp = next;
        }

        // We start with ring[0] at 12:00.
        return dp[0];
    }

    public static void main(String[] args) {
        FreedomTrail sol = new FreedomTrail();

        System.out.println("Test 1 -> " + sol.findRotateSteps("godding", "gd"));  // expected 4
        System.out.println("Test 2 -> " + sol.findRotateSteps("abcde", "ade"));   // expected 6
    }
}

/* COMPLEXITY: Time O(n^2 * m), Space O(n) with the rolling dp (n=ring len, m=key len).
 * TIPS/GOTCHAS: Rotation cost on a CIRCLE is min(d, n - d), not just d. Always add 1
 * per character for the button press; the start index is fixed at ring position 0. */
