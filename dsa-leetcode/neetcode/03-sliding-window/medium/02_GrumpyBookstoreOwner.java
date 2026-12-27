/*
Problem 02: Grumpy Bookstore Owner  [Sliding Window | Medium]
LeetCode: 1052 - https://leetcode.com/problems/grumpy-bookstore-owner/

--- PROBLEM STATEMENT ---
There is a bookstore owner whose store is open for n minutes. You are given customers (an array
where customers[i] is the number of customers entering during minute i) and grumpy (where
grumpy[i] is 1 if the owner is grumpy that minute, else 0). When the owner is grumpy, those
customers leave unsatisfied; otherwise they are satisfied. The owner can use a secret technique
to stay NOT grumpy for exactly minutes consecutive minutes, but only once. Return the maximum
number of customers that can be satisfied throughout the day.

Constraints:
  n == customers.length == grumpy.length
  1 <= minutes <= n <= 2 * 10^4
  0 <= customers[i] <= 1000
  grumpy[i] is 0 or 1

Worked example:
  Input: customers = [1,0,1,2,1,1,7,5], grumpy = [0,1,0,1,0,1,0,1], minutes = 3
  Output: 16
  Explanation: Keep calm during the last 3 minutes; satisfied = 1+1+1+1+7+5 = 16.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Always-satisfied customers (minutes where grumpy is 0) are guaranteed. For the bonus, try every
possible starting minute for the calm window: for each start, sum the grumpy-minute customers it
recovers, and keep the best. Add base satisfaction plus the best recovery. Summing each window
naively is O(minutes) per start over O(n) starts -> O(n*minutes) time, O(1) space; too slow when
both are large.

--- OPTIMAL (how I'd explain it in an interview) ---
Split into two parts. First, sum all customers on non-grumpy minutes—these are always satisfied
regardless of where we apply the technique. Second, the technique only adds value on grumpy
minutes, so slide a fixed window of size `minutes` over the array tracking the sum of customers
that occur on grumpy minutes inside the window; that is exactly the extra customers recovered.
Track the maximum recoverable sum with the sliding window. Answer = base satisfaction + max
recovery. O(n) time, O(1) space.
*/

class GrumpyBookstoreOwner {

    public int maxSatisfied(int[] customers, int[] grumpy, int minutes) {
        int baseSatisfied = 0;     // customers satisfied even without the technique
        int windowRecover = 0;     // grumpy-minute customers currently inside the window
        int maxRecover = 0;        // best extra recovered by placing the calm window

        for (int i = 0; i < customers.length; i++) {
            // Non-grumpy minutes are always satisfied.
            if (grumpy[i] == 0) {
                baseSatisfied += customers[i];
            } else {
                // Grumpy minute: only recoverable if covered by the calm window.
                windowRecover += customers[i];
            }

            // Shrink the window once it exceeds `minutes`: drop the element leaving on the left.
            if (i >= minutes) {
                int left = i - minutes;
                if (grumpy[left] == 1) {
                    windowRecover -= customers[left];
                }
            }

            // Track the maximum customers the technique can recover.
            maxRecover = Math.max(maxRecover, windowRecover);
        }

        return baseSatisfied + maxRecover;
    }

    public static void main(String[] args) {
        GrumpyBookstoreOwner sol = new GrumpyBookstoreOwner();
        System.out.println(sol.maxSatisfied(
                new int[]{1, 0, 1, 2, 1, 1, 7, 5},
                new int[]{0, 1, 0, 1, 0, 1, 0, 1}, 3)); // 16
        System.out.println(sol.maxSatisfied(new int[]{1}, new int[]{0}, 1)); // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Count non-grumpy minutes as base; the window only ever recovers grumpy-minute customers. */
