/*
Problem 09: Count all Valid Pickup and Delivery Options  [1-D Dynamic Programming | Hard]
LeetCode: 1359 - https://leetcode.com/problems/count-all-valid-pickup-and-delivery-options/

--- PROBLEM STATEMENT ---
Given n orders, each order has a pickup and a delivery service. Count all valid sequences of
pickup/delivery events such that for every order, its delivery happens AFTER its pickup. There are
2n events total. Return the count modulo 1e9 + 7.

Constraints:
  - 1 <= n <= 500

Example:
  Input: n = 2
  Output: 6
  (Valid orderings of P1,D1,P2,D2 where each Pi precedes its Di: e.g. P1 P2 D1 D2, P1 P2 D2 D1, etc.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to generate all (2n)! permutations of the 2n events and discard any in which
some delivery precedes its matching pickup. For n=500 that's 1000! permutations - astronomically
impossible. Even for small n it wastes effort generating and validating arrangements that share
structure, with no reuse.

--- OPTIMAL (how I'd explain it in an interview) ---
Build the answer order by order. Suppose we have a valid arrangement of (i-1) orders occupying
2(i-1) slots. Inserting the i-th order adds 2 new events into 2i-1 existing gaps (positions). The
pickup can go in any of the available slots, and the delivery must go AFTER it. Counting ordered
placements, the number of ways to insert this order's pickup-then-delivery into the existing
sequence is (2i-1) + (2i-2) + ... + 1 = (2i-1)*2i/2 = (2i-1)*i. So f(n) = f(n-1) * (2i-1) * i,
giving a simple O(n) product modulo 1e9+7.
*/

class CountAllValidPickupAndDeliveryOptions {
    static final int MOD = 1_000_000_007;

    public int countOrders(int n) {
        long ans = 1;
        // Add orders one at a time; the i-th order can be inserted in (2i-1)*i valid ways.
        for (int i = 1; i <= n; i++) {
            long ways = (long) (2 * i - 1) * i % MOD; // pickup slot choices * delivery-after choices
            ans = ans * ways % MOD;
        }
        return (int) ans;
    }

    public static void main(String[] args) {
        CountAllValidPickupAndDeliveryOptions s = new CountAllValidPickupAndDeliveryOptions();
        System.out.println(s.countOrders(1)); // 1
        System.out.println(s.countOrders(2)); // 6
        System.out.println(s.countOrders(3)); // 90
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The per-step multiplier (2i-1)*i comes from inserting a pickup into any of 2i-1
   gaps and the delivery into any later gap. Cast to long before %MOD to avoid 32-bit overflow. */
