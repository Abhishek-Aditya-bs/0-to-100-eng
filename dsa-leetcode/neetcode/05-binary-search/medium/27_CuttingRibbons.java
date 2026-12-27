/*
Problem 27: Cutting Ribbons  [Binary Search | Medium]
LeetCode: 1891 - https://leetcode.com/problems/cutting-ribbons/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an integer array ribbons, where ribbons[i] is the length of the i-th
ribbon, and an integer k. You may cut any ribbon into any number of positive-integer
length segments, or leave it uncut. A ribbon of length L cut into segments of length x
yields floor(L / x) usable pieces (any remainder is thrown away). Goal: obtain at least k
ribbons that ALL share the same positive integer length. Return the MAXIMUM such length,
or 0 if you cannot make k ribbons of any common length.

Constraints:
  1 <= ribbons.length <= 1e5
  1 <= ribbons[i] <= 1e5
  1 <= k <= 1e9

Example:
  Input: ribbons = [7,5,9], k = 4
  Output: 4
  (Cuts: 7->{4,3}, 5->{4,1}, 9->{4,4,1} gives four pieces of length 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every candidate length x from max(ribbons) down to 1. For each x, sum floor(r / x)
over all ribbons; the first x giving a total >= k is the answer. This is
O(max(ribbons) * N) which with values and N up to 1e5 is ~1e10 operations, too slow. It
ignores that the feasibility of x is monotonic.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of pieces obtainable is monotonic in the cut length: a smaller length always
yields at least as many pieces as a larger length. So feasibility ("can I get >= k
pieces of length x?") is true for all x up to some threshold and false above it. Binary
search the answer over lengths in [1, max(ribbons)]: for a mid length, compute total
pieces = sum(floor(r / mid)); if >= k, mid is feasible so search higher, else search
lower. Return the largest feasible length (0 if even length 1 cannot reach k).
*/

class CuttingRibbons {

    int maxLength(int[] ribbons, int k) {
        int hi = 0;
        for (int r : ribbons) hi = Math.max(hi, r); // search space upper bound = longest ribbon

        int lo = 1, best = 0; // best feasible length found; 0 means impossible
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;            // candidate common length
            if (countPieces(ribbons, mid) >= k) {
                best = mid;      // feasible: record it and try a longer length
                lo = mid + 1;
            } else {
                hi = mid - 1;    // not enough pieces at this length; cut shorter
            }
        }
        return best;
    }

    // Total pieces of length 'len' obtainable across all ribbons (use long to avoid overflow).
    private long countPieces(int[] ribbons, int len) {
        long total = 0;
        for (int r : ribbons) total += r / len; // integer division discards leftover scrap
        return total;
    }

    public static void main(String[] args) {
        CuttingRibbons s = new CuttingRibbons();
        System.out.println(s.maxLength(new int[]{7, 5, 9}, 4));   // 4
        System.out.println(s.maxLength(new int[]{9, 7, 5}, 3));   // 5
        System.out.println(s.maxLength(new int[]{5, 7, 9}, 22));  // 0
    }
}

/* COMPLEXITY: Time O(N * log(max(ribbons))), Space O(1).
   TIPS/GOTCHAS: k can be up to 1e9 so accumulate piece counts in a long; the search is over
   the ANSWER (length), not over array indices; remember to return 0 when even length 1 fails. */
