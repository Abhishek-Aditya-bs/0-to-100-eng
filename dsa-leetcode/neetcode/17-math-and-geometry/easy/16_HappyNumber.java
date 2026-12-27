/*
Problem 16: Happy Number  [Math & Geometry | Easy]
LeetCode: 202 - https://leetcode.com/problems/happy-number/

--- PROBLEM STATEMENT ---
Write an algorithm to determine if a number n is happy.
A happy number is defined by the following process: starting with any positive
integer, replace the number by the sum of the squares of its digits. Repeat the
process until the number equals 1 (happy) or it loops endlessly in a cycle that
does NOT include 1 (not happy). Return true if n is a happy number, else false.
Constraints: 1 <= n <= 2^31 - 1.

Example:
  Input: n = 19 -> Output: true
  1^2 + 9^2 = 82; 8^2 + 2^2 = 68; 6^2 + 8^2 = 100; 1^2 + 0^2 + 0^2 = 1. Happy.
  Input: n = 2 -> Output: false (enters a cycle 4,16,37,58,89,145,42,20,4,...).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly compute the sum of squares of digits and store every value we have
seen in a HashSet. If we reach 1 the number is happy; if we revisit a value
already in the set we have found a cycle and return false. The chain length until
1 or a repeat is bounded, so this is effectively O(log n) work per step with a set
of seen values, using O(log n) extra space for the set.

--- OPTIMAL (how I'd explain it in an interview) ---
Observe that the digit-square-sum sequence is a linked-list-like chain that either
terminates at 1 or cycles. This is exactly cycle detection, so we apply Floyd's
tortoise-and-hare: a slow pointer advances one step, a fast pointer two steps. If
they meet at 1, it is happy; if they meet at any other value, a non-1 cycle exists
and it is not happy. This avoids the HashSet entirely, giving O(1) extra space.
*/

class HappyNumber {

    public boolean isHappy(int n) {
        int slow = n;                 // moves one step per iteration
        int fast = next(n);           // moves two steps per iteration
        // Loop until they collide or fast reaches 1.
        while (fast != 1 && slow != fast) {
            slow = next(slow);        // 1 step
            fast = next(next(fast));  // 2 steps
        }
        return fast == 1;             // reached 1 => happy; else met in a cycle
    }

    // Sum of squares of the digits of x.
    private int next(int x) {
        int sum = 0;
        while (x > 0) {
            int d = x % 10;
            sum += d * d;
            x /= 10;
        }
        return sum;
    }

    public static void main(String[] args) {
        HappyNumber sol = new HappyNumber();
        System.out.println("19 -> " + sol.isHappy(19)); // true
        System.out.println("2  -> " + sol.isHappy(2));  // false
        System.out.println("1  -> " + sol.isHappy(1));  // true
        System.out.println("7  -> " + sol.isHappy(7));  // true
    }
}

/* COMPLEXITY: Time O(log n) per step, Space O(1) with Floyd's cycle detection.
   TIPS/GOTCHAS: The sequence always terminates (1) or cycles - no infinite growth. Floyd avoids the HashSet; the meeting value being 1 vs not is the answer. */
