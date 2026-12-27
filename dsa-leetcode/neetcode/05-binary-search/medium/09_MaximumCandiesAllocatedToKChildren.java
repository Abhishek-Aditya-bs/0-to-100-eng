/*
Problem 09: Maximum Candies Allocated to K Children  [Binary Search | Medium]
LeetCode: 2226 - https://leetcode.com/problems/maximum-candies-allocated-to-k-children/

--- PROBLEM STATEMENT ---
You are given an array candies where candies[i] is the number of candies in the i-th pile,
and an integer k. You may divide each pile into any number of SUB-PILES but cannot merge
piles. You must give each of the k children the SAME number of candies (each child gets one
sub-pile); leftover candies may be discarded. Return the maximum number of candies each child
can get. If you cannot give every child at least 1 candy, return 0.
Constraints: 1 <= candies.length <= 10^5 ; 1 <= candies[i] <= 10^7 ; 1 <= k <= 10^12.
Example:
  Input:  candies = [5,8,6], k = 3
  Output: 5  (split into piles of 5,5,5 -> 3 children get 5 each)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every candidate portion size x from 1 up to max(candies). For each x, sum floor(pile/x)
over all piles to count how many children of x candies we can serve, and keep the largest x
that serves >= k children. With max(candies) up to 10^7 and n up to 10^5 this is ~10^12
operations, far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of children we can serve with portion size x is monotonically NON-INCREASING in x.
So binary search x over [1, max(candies)]. For each candidate, count children = sum
floor(pile/x); if that count >= k the portion is feasible so try a bigger x (lo = mid+1, record
it), otherwise shrink (hi = mid-1). The largest feasible x is the answer; 0 if even x=1 can't
serve k children. Runs in O(n log(max candy)) time, O(1) space.
*/

class MaximumCandiesAllocatedToKChildren {

    public int maximumCandies(int[] candies, long k) {
        int hi = 0;
        for (int c : candies) hi = Math.max(hi, c); // largest portion worth trying
        int lo = 1, ans = 0;
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (childrenServed(candies, mid) >= k) { // feasible -> try a larger portion
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;                         // too large -> shrink portion
            }
        }
        return ans; // 0 if never feasible
    }

    // How many children can each get exactly `portion` candies.
    private long childrenServed(int[] candies, int portion) {
        long count = 0;
        for (int c : candies) count += c / portion; // each pile yields floor(c/portion) sub-piles
        return count;
    }

    public static void main(String[] args) {
        MaximumCandiesAllocatedToKChildren s = new MaximumCandiesAllocatedToKChildren();
        System.out.println(s.maximumCandies(new int[]{5, 8, 6}, 3)); // 5
        System.out.println(s.maximumCandies(new int[]{2, 5}, 11));   // 0
    }
}

/* COMPLEXITY: Time O(n log(max candy)), Space O(1).
   TIPS/GOTCHAS: k can be up to 10^12 -> take k as long and accumulate the served count in a
   long; piles can be split but never merged, so the count is sum of floor(pile/portion). */
