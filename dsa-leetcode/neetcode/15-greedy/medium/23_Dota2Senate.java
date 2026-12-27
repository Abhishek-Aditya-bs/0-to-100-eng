/*
Problem 23: Dota2 Senate  [Greedy | Medium]
LeetCode: 649 - https://leetcode.com/problems/dota2-senate/

--- PROBLEM STATEMENT ---
The senate consists of senators from two parties: Radiant ('R') and Dire ('D'), given as a
string senate where each char is the party of a senator in order. The voting happens in rounds.
In each round, each senator (in order, repeating) may exercise one of two rights: ban one other
senator from all subsequent rounds (that senator loses all rights), or, if they are the only
party with remaining senators, announce victory. Senators act greedily/optimally for their own
party. Return "Radiant" or "Dire" - the party that will eventually declare victory.

Constraints: 1 <= senate.length <= 10^4; senate[i] is 'R' or 'D'.

Example:
  Input:  senate = "RDD"
  Output: "Dire"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive simulation walks the senator list repeatedly, and for each acting senator scans forward
to find the nearest opposing senator to ban, marking them out. Re-scanning the list each turn to
find the next victim can be O(n) per ban, and with O(n) bans that's O(n^2) in the worst case,
plus awkward bookkeeping for "wrap-around" ordering.

--- OPTIMAL (how I'd explain it in an interview) ---
The optimal greedy ban is always: the senator currently acting bans the very next opposing
senator in turn order (the soonest enemy who would otherwise act). Model this with two queues
holding the indices of R and D senators. Each round pop the front of both queues; whoever has the
smaller index acts first and bans the other, then re-enters the queue at the back with index + n
(it gets to act again in the next full pass). Repeat until one queue empties. This is O(n).
*/

import java.util.ArrayDeque;
import java.util.Queue;

class Dota2Senate {
    public String predictPartyVictory(String senate) {
        int n = senate.length();
        Queue<Integer> radiant = new ArrayDeque<>(); // indices of surviving Radiant senators
        Queue<Integer> dire = new ArrayDeque<>();    // indices of surviving Dire senators
        for (int i = 0; i < n; i++) {
            if (senate.charAt(i) == 'R') radiant.offer(i);
            else dire.offer(i);
        }
        // Each round: the earlier-indexed senator bans the other party's front senator.
        while (!radiant.isEmpty() && !dire.isEmpty()) {
            int r = radiant.poll();
            int d = dire.poll();
            if (r < d) {
                // Radiant acts first, bans this Dire senator; Radiant re-queues for next pass.
                radiant.offer(r + n);
            } else {
                // Dire acts first, bans this Radiant senator; Dire re-queues for next pass.
                dire.offer(d + n);
            }
        }
        return radiant.isEmpty() ? "Dire" : "Radiant";
    }

    public static void main(String[] args) {
        Dota2Senate s = new Dota2Senate();
        System.out.println(s.predictPartyVictory("RD"));   // Radiant
        System.out.println(s.predictPartyVictory("RDD"));  // Dire
    }
}

/* COMPLEXITY: Time O(n) (each senator dequeued a bounded number of times), Space O(n).
   TIPS/GOTCHAS: Adding +n on re-queue preserves correct round-order across passes. Smaller
   index always acts first - that's the greedy ban target. */
