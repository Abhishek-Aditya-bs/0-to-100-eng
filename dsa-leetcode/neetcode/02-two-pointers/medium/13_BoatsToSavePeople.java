/*
Problem 13: Boats to Save People  [Two Pointers | Medium]
LeetCode: 881 - https://leetcode.com/problems/boats-to-save-people/

--- PROBLEM STATEMENT ---
You are given an array people where people[i] is the weight of the i-th person, and an infinite
number of boats where each boat can carry a maximum weight of limit. Each boat carries AT MOST
TWO people at the same time, provided the sum of the weight of those people is at most limit.
Return the MINIMUM number of boats to carry every given person.

Key constraints:
  - 1 <= people.length <= 5 * 10^4
  - 1 <= people[i] <= limit <= 3 * 10^4
  (it is guaranteed every person can fit in a boat alone, since people[i] <= limit)

Example:
  Input:  people = [3,2,2,1], limit = 3
  Output: 3
  Explanation: Boats: (1,2), (2), (3). Three boats.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try all ways of grouping people into boats of size 1 or 2 and minimize the
boat count. Exploring all pairings is exponential. A weaker greedy without sorting (e.g. pairing
in input order) can be wrong because a heavy person might wrongly pair with another heavy person.
We want a provably optimal greedy.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: sort the weights. The heaviest remaining person must take a boat regardless; the
best companion to put with them is the LIGHTEST remaining person, because if even the lightest
can't fit, nobody can, and if they fit we've used the boat optimally. So sort and use two
pointers: lo (lightest) and hi (heaviest). If people[lo] + people[hi] <= limit, they share a
boat (advance both); otherwise the heaviest goes alone (advance hi). Each boat increments the
count. This is O(n log n) from sorting, O(n) for the sweep.
*/

import java.util.Arrays;

class BoatsToSavePeople {

    public int numRescueBoats(int[] people, int limit) {
        Arrays.sort(people);                       // ascending so we can pair light with heavy
        int lo = 0, hi = people.length - 1;        // two pointers
        int boats = 0;

        while (lo <= hi) {
            // the heaviest (hi) always boards; try to also seat the lightest (lo)
            if (people[lo] + people[hi] <= limit) {
                lo++;                              // lightest also fits -> board together
            }
            hi--;                                  // heaviest is now seated either way
            boats++;                               // one boat used
        }
        return boats;
    }

    public static void main(String[] args) {
        BoatsToSavePeople sol = new BoatsToSavePeople();

        System.out.println(sol.numRescueBoats(new int[]{1, 2}, 3));        // 1
        System.out.println(sol.numRescueBoats(new int[]{3, 2, 2, 1}, 3));  // 3
        System.out.println(sol.numRescueBoats(new int[]{3, 5, 3, 4}, 5));  // 4
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(1) extra.
   TIPS/GOTCHAS: A boat holds at most TWO people. The greedy works because each boat must hold
   the current heaviest person; pairing them with the lightest is never worse than any alternative. */
