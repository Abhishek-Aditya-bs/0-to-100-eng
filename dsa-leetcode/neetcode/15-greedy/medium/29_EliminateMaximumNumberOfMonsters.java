/*
Problem 29: Eliminate Maximum Number of Monsters  [Greedy | Medium]
LeetCode: 1921 - https://leetcode.com/problems/eliminate-maximum-number-of-monsters/

--- PROBLEM STATEMENT ---
A game has n monsters approaching your city. dist[i] is the initial distance (in km) of the i-th
monster from the city, and speed[i] is its speed in km per minute. You have a weapon that can be
fired once per minute and instantly eliminates one monster; the weapon is not ready at minute 0.
A monster reaches the city when its distance hits 0; if any monster reaches the city, you lose.
Each minute, before you can fire, monsters move. Return the maximum number of monsters you can
eliminate before losing (or eliminate all of them).

Constraints: n == dist.length == speed.length; 1 <= n <= 10^5; 1 <= dist[i],speed[i] <= 10^5.

Example:
  Input:  dist = [1,3,4], speed = [1,1,1]
  Output: 3   (arrival times 1,3,4 minutes; fire at minutes 0,1,2 -> all eliminated)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive simulation steps minute by minute: each minute advance every monster, check if any has
arrived, then fire at one. Recomputing arrivals and scanning all monsters every minute makes this
roughly O(n^2) in the worst case, and it's fiddly to decide which monster to shoot without a
sorting insight.

--- OPTIMAL (how I'd explain it in an interview) ---
Each monster's arrival time = ceil(dist / speed) = the minute it would reach the city. To survive
as long as possible we should shoot whichever monster arrives soonest first, so sort arrival times
ascending. Then at minute m (0-indexed: we fire at minutes 0,1,2,...), we can eliminate the m-th
monster only if its arrival time is strictly greater than m (it hasn't reached the city by the
time we fire). Iterate sorted arrivals; the first index i where arrival[i] <= i means that monster
reaches us before we can shoot - return i. If none, we eliminate all n. Sorting dominates: O(n log n).
*/

import java.util.Arrays;

class EliminateMaximumNumberOfMonsters {
    public int eliminateMaximum(int[] dist, int[] speed) {
        int n = dist.length;
        int[] arrival = new int[n];                  // minute each monster reaches the city
        for (int i = 0; i < n; i++) {
            // ceil(dist/speed) using integer math: minutes until it arrives.
            arrival[i] = (dist[i] + speed[i] - 1) / speed[i];
        }
        Arrays.sort(arrival);                        // shoot soonest-arriving monsters first
        for (int i = 0; i < n; i++) {
            // At minute i we fire; if this monster already arrived (arrival <= i), we lose now.
            if (arrival[i] <= i) return i;           // eliminated i monsters before losing
        }
        return n;                                    // survived long enough to kill them all
    }

    public static void main(String[] args) {
        EliminateMaximumNumberOfMonsters s = new EliminateMaximumNumberOfMonsters();
        System.out.println(s.eliminateMaximum(new int[]{1, 3, 4}, new int[]{1, 1, 1})); // 3
        System.out.println(s.eliminateMaximum(new int[]{1, 1, 2, 3}, new int[]{1, 1, 1, 1})); // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Arrival = ceil(dist/speed). The comparison is arrival[i] <= i (strict-arrival
   means a monster that arrives exactly at minute i hits before you fire). Sort ascending. */
