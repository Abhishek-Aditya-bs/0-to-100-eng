/*
Problem 01: Climbing Stairs  [1-D Dynamic Programming | Easy]
LeetCode: 70 - https://leetcode.com/problems/climbing-stairs/

--- PROBLEM STATEMENT ---
You are climbing a staircase. It takes n steps to reach the top. Each time you can
either climb 1 or 2 steps. In how many distinct ways can you climb to the top?
Constraints: 1 <= n <= 45.
Example:
  Input: n = 3
  Output: 3   (ways: 1+1+1, 1+2, 2+1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively try every choice at each step: from the current step take 1 step or take
2 steps, and recurse until we either land exactly on n (count it) or overshoot (discard).
This explores the full binary recursion tree of choices. Because the same sub-step is
recomputed many times, the time complexity is exponential, roughly O(2^n), with O(n)
recursion-stack space. It works for tiny n but blows up well before n = 45.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of ways to reach step i equals the ways to reach step i-1 (then take 1 step)
plus the ways to reach step i-2 (then take 2 steps): ways(i) = ways(i-1) + ways(i-2).
That is exactly the Fibonacci recurrence. I compute it bottom-up, and since each value
only depends on the previous two, I keep just two rolling variables instead of a full
array. This gives O(n) time and O(1) space.
*/

class ClimbingStairs {
    static int climbStairs(int n) {
        // Base cases: 1 way for n=1, 2 ways for n=2.
        if (n <= 2) return n;
        int prev2 = 1; // ways to reach step 1
        int prev1 = 2; // ways to reach step 2
        // Build up from step 3 to n using the Fibonacci recurrence.
        for (int i = 3; i <= n; i++) {
            int cur = prev1 + prev2; // ways(i) = ways(i-1) + ways(i-2)
            prev2 = prev1;           // shift the window forward
            prev1 = cur;
        }
        return prev1; // ways to reach step n
    }

    public static void main(String[] args) {
        System.out.println(climbStairs(3)); // 3
        System.out.println(climbStairs(5)); // 8
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: It's just Fibonacci; handle n<=2 directly. n<=45 fits comfortably in int. */
