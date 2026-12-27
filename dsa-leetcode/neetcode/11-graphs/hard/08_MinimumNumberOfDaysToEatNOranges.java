/*
Problem 08: Minimum Number of Days to Eat N Oranges  [Graphs | Hard]
LeetCode: 1553 - https://leetcode.com/problems/minimum-number-of-days-to-eat-n-oranges/

--- PROBLEM STATEMENT ---
There are n oranges in the kitchen. Each day you may do EXACTLY ONE of:
  1. Eat one orange.
  2. If the number of remaining oranges is divisible by 2, eat n/2 of them.
  3. If the number of remaining oranges is divisible by 3, eat 2*(n/3) of them.
You may only choose one action per day. Return the minimum number of days to eat
all n oranges.

Constraints: 1 <= n <= 2 * 10^9.

Example:
  Input:  n = 10
  Output: 4
  Day 1: eat 1 -> 9. Day 2: eat 6 (2*9/3) -> 3. Day 3: eat 2 (2*3/3) -> 1.
  Day 4: eat 1 -> 0. Total 4 days.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Model states as a graph where node n connects (cost 1 day) to n-1, and to n/2 when
even, and to n/3 when divisible by 3, then BFS from n to 0. Plain BFS over every
integer down to 0 visits up to O(n) states, which is far too many for n up to
2*10^9. Even decrementing by one to reach a divisible number wastes enormous
breadth. Space is O(n) for the visited set.

--- OPTIMAL (how I'd explain it in an interview) ---
The big jumps (halving / thirding) are what shrink n fast, so we never want to eat
single oranges except to align n to a multiple of 2 or 3. Use top-down memoized
recursion: days(n) = 1 + min( n%2 + days(n/2), n%3 + days(n/3) ), with base case
n <= 1 returning n. The n%2 / n%3 terms are the single-orange days needed to reach
divisibility before taking the big jump. Memoize in a HashMap because n is huge;
the reachable states are only O(log^2 n).
*/

import java.util.HashMap;
import java.util.Map;

class MinimumNumberOfDaysToEatNOranges {
    private Map<Long, Integer> memo = new HashMap<>();

    public int minDays(int n) {
        return solve(n);
    }

    private int solve(long n) {
        if (n <= 1) return (int) n; // 0 oranges -> 0 days, 1 orange -> 1 day
        if (memo.containsKey(n)) return memo.get(n);

        // Eat n%2 singles to reach an even count, then halve; same idea for /3.
        int viaHalf = (int) (n % 2) + 1 + solve(n / 2);
        int viaThird = (int) (n % 3) + 1 + solve(n / 3);
        int best = Math.min(viaHalf, viaThird);

        memo.put(n, best);
        return best;
    }

    public static void main(String[] args) {
        MinimumNumberOfDaysToEatNOranges sol = new MinimumNumberOfDaysToEatNOranges();
        System.out.println(sol.minDays(10)); // 4
        System.out.println(new MinimumNumberOfDaysToEatNOranges().minDays(6)); // 3
        System.out.println(new MinimumNumberOfDaysToEatNOranges().minDays(56)); // 6
    }
}

/* COMPLEXITY: Time O(log^2 n) reachable states, Space O(log^2 n) for memo.
   TIPS/GOTCHAS: Never iterate over every integer; only the /2 and /3 transitions
   matter, with n%2 / n%3 single-eat days to align. Use long keys since n can be
   up to 2e9 (fits int but recursion args stay clean as long). */
