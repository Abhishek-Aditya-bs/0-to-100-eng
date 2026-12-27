/*
Problem 16: Hand of Straights  [Greedy | Medium]
LeetCode: 846 - https://leetcode.com/problems/hand-of-straights/

--- PROBLEM STATEMENT ---
Alice has a hand of cards given as an integer array hand. She wants to rearrange the cards into groups
so that each group is exactly groupSize cards and forms a run of consecutive increasing values. Return
true if it is possible to rearrange all the cards this way, otherwise false.
Constraints: 1 <= hand.length <= 10^4, 0 <= hand[i] <= 10^9, 1 <= groupSize <= hand.length.
Example: Input hand = [1,2,3,6,2,3,4,7,8], groupSize = 3  Output: true  ([1,2,3],[2,3,4],[6,7,8]).
Counterexample: hand = [1,2,3,4,5], groupSize = 4 -> false (length not divisible by groupSize).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort the cards, then repeatedly pull out a straight: take the smallest remaining card and try to find
groupSize consecutive values by linearly searching/removing each next value from the remaining list.
Searching and removing from a list/array each time costs O(n) and we form n/groupSize groups, so the
naive removal version is roughly O(n^2). It is correct but the repeated linear scans/deletions are slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Count card frequencies in a TreeMap (sorted by value). The smallest available card MUST be the start of
some straight, so greedily build a run of groupSize consecutive values from it, decrementing each value's
count and removing keys that hit zero. If any required consecutive value is missing or runs out, it is
impossible. Repeat until the map is empty. Length must be divisible by groupSize as a quick gate.
Using a sorted map gives O(n log n) overall. Time O(n log n), space O(n).
*/

import java.util.TreeMap;
import java.util.Map;

class HandOfStraights {
    public boolean isNStraightHand(int[] hand, int groupSize) {
        if (hand.length % groupSize != 0) return false; // can't partition evenly
        // sorted frequency map: smallest key always available at firstKey()
        TreeMap<Integer, Integer> count = new TreeMap<>();
        for (int c : hand) count.merge(c, 1, Integer::sum);

        while (!count.isEmpty()) {
            int start = count.firstKey();          // smallest leftover must begin a straight
            for (int v = start; v < start + groupSize; v++) {
                Integer freq = count.get(v);
                if (freq == null) return false;    // a consecutive value is missing -> fail
                if (freq == 1) count.remove(v);    // last copy used up; drop the key
                else count.put(v, freq - 1);       // otherwise just consume one copy
            }
        }
        return true;
    }

    public static void main(String[] args) {
        HandOfStraights s = new HandOfStraights();
        System.out.println(s.isNStraightHand(new int[]{1, 2, 3, 6, 2, 3, 4, 7, 8}, 3)); // true
        System.out.println(s.isNStraightHand(new int[]{1, 2, 3, 4, 5}, 4));             // false
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Always anchor each group at the current smallest key. Quick divisibility check avoids wasted work.
   This is identical to LeetCode 1296 "Divide Array in Sets of K Consecutive Numbers". */
