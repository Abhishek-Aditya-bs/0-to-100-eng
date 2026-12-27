/*
Problem 07: Koko Eating Bananas  [Binary Search | Medium]
LeetCode: 875 - https://leetcode.com/problems/koko-eating-bananas/

--- PROBLEM STATEMENT ---
Koko has n piles of bananas; piles[i] is the count in the i-th pile. The guards return in
h hours. Each hour Koko picks ONE pile and eats up to k bananas from it; if the pile has
fewer than k she eats it all and stops for that hour (a pile can take multiple hours but
only one pile is touched per hour). Return the minimum integer eating speed k such that she
finishes all piles within h hours.
Constraints: 1 <= n <= 10^4 ; n <= h <= 10^9 ; 1 <= piles[i] <= 10^9.
Example:
  Input:  piles = [3,6,7,11], h = 8
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every speed k from 1 up to max(piles). For each k, sum ceil(pile/k) over all piles to
get the hours needed and return the first k that fits within h. That is O(max(piles) * n)
time, which with values up to 10^9 is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The hours-needed function is monotonic in k: a larger speed never needs more hours. So binary
search k over [1, max(piles)]. For a candidate speed, compute total hours = sum of
ceil(pile/k); if it is <= h the speed is feasible, so try smaller (hi = mid), otherwise go
faster (lo = mid+1). This converges to the minimum feasible k in O(n log(max pile)) time,
O(1) space.
*/

class KokoEatingBananas {

    public int minEatingSpeed(int[] piles, int h) {
        int lo = 1, hi = 0;
        for (int p : piles) hi = Math.max(hi, p); // fastest meaningful speed = largest pile
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (hoursNeeded(piles, mid) <= h) hi = mid; // feasible -> try a slower speed
            else lo = mid + 1;                           // too slow -> speed up
        }
        return lo; // smallest feasible speed
    }

    // Hours to finish all piles at speed k = sum of ceil(pile / k).
    private long hoursNeeded(int[] piles, int k) {
        long hours = 0;
        for (int p : piles) hours += (p + k - 1L) / k; // ceiling division
        return hours;
    }

    public static void main(String[] args) {
        KokoEatingBananas s = new KokoEatingBananas();
        System.out.println(s.minEatingSpeed(new int[]{3, 6, 7, 11}, 8));      // 4
        System.out.println(s.minEatingSpeed(new int[]{30, 11, 23, 4, 20}, 5)); // 30
    }
}

/* COMPLEXITY: Time O(n log(max pile)), Space O(1).
   TIPS/GOTCHAS: Accumulate hours in a long (n up to 10^4 * ceil could exceed int);
   search space is [1, max(piles)] - speed 0 is invalid and >max never helps. */
