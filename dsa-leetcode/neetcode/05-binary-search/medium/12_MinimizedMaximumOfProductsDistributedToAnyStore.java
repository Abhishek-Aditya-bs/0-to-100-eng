/*
Problem 12: Minimized Maximum of Products Distributed to Any Store  [Binary Search | Medium]
LeetCode: 2064 - https://leetcode.com/problems/minimized-maximum-of-products-distributed-to-any-store/

--- PROBLEM STATEMENT ---
You are given an integer n (number of specialty retail stores) and a 0-indexed integer array
quantities where quantities[i] is the number of products of the i-th product type. You must
distribute all products to the n stores following these rules:
  - All products of any single type must be distributed (none left over).
  - A store can only sell products of ONE type (a store may also receive zero products).
The "distribution cost" of a store is the number of products given to it. Return the minimum
possible value of the maximum distribution cost across all stores.
Constraints: 1 <= n <= 1e5, 1 <= quantities.length <= min(n, 1e5), 1 <= quantities[i] <= 1e5.

Example:
  Input: n = 6, quantities = [11,6]
  Output: 3
  Explanation: Type 0 (11) split into 4 stores as 2+3+3+3, type 1 (6) into 2 stores as 3+3.
               Max load on any store is 3, the minimum achievable.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every candidate value for the maximum load x, starting from 1 upward,
and for each x compute how many stores are needed to keep every store at or below x products. If
the required stores fit within n, x works. Scanning x linearly from 1 to max(quantities) and doing
an O(m) feasibility check each time is O(maxQ * m), which is up to ~1e10 and too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Feasibility is monotonic in x: if max-load x works (uses <= n stores), any larger x also works. So
binary search x over [1, max(quantities)]. For a candidate x, each product type i needs
ceil(quantities[i] / x) stores; sum these. If the total <= n, x is feasible — try smaller; else try
larger. Use ceiling division as (q + x - 1) / x. Runtime is O(m log(maxQ)).
*/

class MinimizedMaximumOfProductsDistributedToAnyStore {

    public int minimizedMaximum(int n, int[] quantities) {
        int lo = 1;                            // a store can carry at least 1 (max-load >= 1)
        int hi = 0;
        for (int q : quantities) hi = Math.max(hi, q);  // upper bound = biggest single type
        while (lo < hi) {                      // binary search on the answer (max load x)
            int mid = lo + (hi - lo) / 2;
            if (storesNeeded(quantities, mid) <= n) {  // fits within n stores?
                hi = mid;                      // feasible -> try smaller max load
            } else {
                lo = mid + 1;                  // infeasible -> need larger max load
            }
        }
        return lo;
    }

    // How many stores are required if no store may exceed `cap` products
    private long storesNeeded(int[] quantities, int cap) {
        long total = 0;
        for (int q : quantities) {
            total += (q + cap - 1) / cap;      // ceil(q / cap) stores for this type
        }
        return total;
    }

    public static void main(String[] args) {
        MinimizedMaximumOfProductsDistributedToAnyStore s =
                new MinimizedMaximumOfProductsDistributedToAnyStore();
        System.out.println(s.minimizedMaximum(6, new int[]{11, 6}));      // 3
        System.out.println(s.minimizedMaximum(7, new int[]{15, 10, 10})); // 5
    }
}

/* COMPLEXITY: Time O(m log(maxQ)) where m = quantities.length, Space O(1).
   TIPS/GOTCHAS: Use ceiling division (q + cap - 1) / cap. Accumulate stores as long to
   avoid overflow; binary-search on the load value, not on the number of stores. */
