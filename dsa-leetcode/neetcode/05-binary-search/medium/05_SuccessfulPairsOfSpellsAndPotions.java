/*
Problem 05: Successful Pairs of Spells and Potions  [Binary Search | Medium]
LeetCode: 2300 - https://leetcode.com/problems/successful-pairs-of-spells-and-potions/

--- PROBLEM STATEMENT ---
You are given two arrays spells and potions (positive integers) of length n and m,
where spells[i] is the strength of the i-th spell and potions[j] is the strength of the
j-th potion. A pair (spell, potion) is successful if spell * potion >= success.
Return an array pairs where pairs[i] is the number of potions that form a successful
pair with the i-th spell.
Constraints: 1 <= n,m <= 10^5 ; 1 <= spells[i],potions[i] <= 10^5 ; 1 <= success <= 10^10.
Example:
  Input:  spells = [5,1,3], potions = [1,2,3,4,5], success = 7
  Output: [4,0,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each spell, iterate over every potion and count how many products meet success.
That is O(n*m) time, O(1) extra space. With both arrays up to 10^5 this is ~10^10
operations, far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort potions ascending. For a spell s, a potion p succeeds when p >= ceil(success / s),
i.e. p >= the minimum required potion strength. Binary search (lower_bound) for that
threshold in the sorted potions; every potion from that index to the end succeeds, so the
count is m - index. Use the equivalent integer condition s * p >= success to avoid floating
point. Sorting is O(m log m) and each of n spells costs O(log m), giving O((n+m) log m).
*/

import java.util.Arrays;

class SuccessfulPairsOfSpellsAndPotions {

    public int[] successfulPairs(int[] spells, int[] potions, long success) {
        Arrays.sort(potions);            // sort once so we can binary search per spell
        int m = potions.length;
        int[] res = new int[spells.length];
        for (int i = 0; i < spells.length; i++) {
            long s = spells[i];
            // Find first index where s * potions[idx] >= success (lower_bound on the product).
            int lo = 0, hi = m;
            while (lo < hi) {
                int mid = lo + (hi - lo) / 2;
                if (s * (long) potions[mid] >= success) hi = mid; // qualifies, try smaller potion
                else lo = mid + 1;                                // too weak, need stronger potion
            }
            res[i] = m - lo; // everything from lo onward succeeds
        }
        return res;
    }

    public static void main(String[] args) {
        SuccessfulPairsOfSpellsAndPotions s = new SuccessfulPairsOfSpellsAndPotions();
        System.out.println(Arrays.toString(
                s.successfulPairs(new int[]{5, 1, 3}, new int[]{1, 2, 3, 4, 5}, 7)));   // [4,0,3]
        System.out.println(Arrays.toString(
                s.successfulPairs(new int[]{3, 1, 2}, new int[]{8, 5, 8}, 16)));        // [2,0,2]
    }
}

/* COMPLEXITY: Time O((n+m) log m), Space O(1) extra (sort in place).
   TIPS/GOTCHAS: success can be up to 10^10 -> use long for the product to avoid int overflow;
   compare s*p >= success rather than dividing to dodge floating-point rounding. */
