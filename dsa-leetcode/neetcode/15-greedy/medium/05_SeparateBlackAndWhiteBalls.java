/*
Problem 05: Separate Black and White Balls  [Greedy | Medium]
LeetCode: 2938 - https://leetcode.com/problems/separate-black-and-white-balls/

--- PROBLEM STATEMENT ---
You are given a 0-indexed binary string s of length n; '1' is a black ball, '0' is a white
ball. In one step you may swap two ADJACENT balls. Return the minimum number of steps to move
all black balls ('1') to the right and all white balls ('0') to the left.
Constraints: 1 <= n <= 10^5, s[i] in {'0','1'}.
Example:
  Input:  s = "100"
  Output: 2   ("100" -> "010" -> "001")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate bubble-sort style: repeatedly scan and swap any adjacent "10" into "01", counting
each swap, until the string is fully sorted (all 0s then all 1s). Each pass is O(n) and there
can be O(n) passes, giving O(n^2) time and O(n) space for the mutable string. That is too slow
for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
The minimum adjacent-swap count to sort equals the number of inversions. Here a black ball
('1') must end up to the right of every white ball; so each '1' must "pass" every '0' that
currently sits to its right. Greedily scan left to right counting black balls seen so far
(ones). Every time we hit a '0', it must move left past all those ones, so add `ones` to the
answer. This counts exactly the inversions in one O(n) pass with O(1) space; use a long
accumulator since the total can exceed int range.
*/

class SeparateBlackAndWhiteBalls {

    public long minimumSteps(String s) {
        long steps = 0;
        long ones = 0; // count of '1's (black balls) seen so far to the left
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '1') {
                ones++;            // another black ball that future whites must pass
            } else {
                // This '0' must move left past every '1' currently on its left.
                steps += ones;
            }
        }
        return steps;
    }

    public static void main(String[] args) {
        SeparateBlackAndWhiteBalls sol = new SeparateBlackAndWhiteBalls();
        System.out.println(sol.minimumSteps("100"));  // 2
        System.out.println(sol.minimumSteps("0111")); // 0 (already grouped)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Answer = inversion count; use long to avoid overflow (up to ~n^2/4).
   Each '0' contributes the number of '1's to its left. */
