/*
Problem 04: Arranging Coins  [Binary Search | Easy]
LeetCode: 441 - https://leetcode.com/problems/arranging-coins/

--- PROBLEM STATEMENT ---
You have n coins and want to build a staircase where the i-th row has exactly i coins.
The last row may be incomplete. Given the integer n, return the number of complete
rows of the staircase you can build.

Constraints:
  1 <= n <= 2^31 - 1

Example:
  Input:  n = 5
  Output: 2
  Explanation: rows are [1] and [2] (3 coins), the 3rd row would need 3 coins but
  only 2 remain, so it is incomplete -> 2 complete rows.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach subtracts coins row by row: take 1 coin for row 1, 2 for row 2,
and so on, incrementing a counter until the remaining coins are fewer than the next
row needs. This is O(sqrt(n)) iterations (since k complete rows use ~k^2/2 coins),
which is acceptable but not the cleverest, and it scans linearly over the row count.

--- OPTIMAL (how I'd explain it in an interview) ---
k complete rows require k*(k+1)/2 coins, so I want the largest k with k*(k+1)/2 <= n.
That target is monotonic in k, so I binary search k over [1, n]. For each mid I test
mid*(mid+1)/2 <= n; if it fits I record it and search higher, otherwise search lower.
I use long for the product to avoid 32-bit overflow since n can reach ~2.1 billion.
(A closed-form alternative is k = floor((sqrt(8n+1) - 1) / 2), but binary search avoids float precision issues.)
*/

class ArrangingCoins {

    public int arrangeCoins(int n) {
        long lo = 1;                         // at least try 1 row
        long hi = n;                         // can't have more rows than coins
        long ans = 0;                        // best (largest) valid row count so far

        while (lo <= hi) {
            long mid = lo + (hi - lo) / 2;   // candidate number of complete rows
            long coinsNeeded = mid * (mid + 1) / 2; // total coins for 'mid' full rows
            if (coinsNeeded <= n) {          // mid rows fit; try to fit more
                ans = mid;
                lo = mid + 1;
            } else {                         // too many coins required; try fewer rows
                hi = mid - 1;
            }
        }
        return (int) ans;                    // answer always fits in int
    }

    public static void main(String[] args) {
        ArrangingCoins sol = new ArrangingCoins();
        System.out.println(sol.arrangeCoins(5)); // 2
        System.out.println(sol.arrangeCoins(8)); // 3
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: mid*(mid+1) overflows int near n=2^31, so use long; the answer is the LARGEST k with k(k+1)/2 <= n. */
