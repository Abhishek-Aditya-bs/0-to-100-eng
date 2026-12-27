/*
Problem 11: Remove K Digits  [Stack | Medium]
LeetCode: 402 - https://leetcode.com/problems/remove-k-digits/

--- PROBLEM STATEMENT ---
Given a string `num` representing a non-negative integer and an integer k, remove exactly
k digits from num so that the resulting number is the smallest possible. Return the result
as a string (with no leading zeros, except the result "0" itself if it becomes empty/zero).

Constraints: 1 <= k <= num.length <= 1e5; num consists of only digits; num has no leading
zeros except when num itself is "0".

Example:
  Input:  num = "1432219", k = 3
  Output: "1219"
  (Remove 4, 3, 2 to get the smallest number.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Brute force is to try every combination of k positions to delete, build each candidate
number, and keep the minimum. There are C(n, k) subsets, which is exponential and totally
infeasible for n up to 1e5. Even a greedy "scan and delete the largest digit k times"
restarts the scan each removal and is O(n*k), still too slow and subtly wrong about
position preference.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: to minimize the number, we want digits in non-decreasing order from the left;
a digit that is larger than the one after it is a bad leading digit and should be removed.
Use a monotonic increasing stack: scan left to right, and while the stack top is greater
than the current digit and we still have removals left (k > 0), pop. Push the current
digit. If k remains after the scan, trim k digits from the end. Finally strip leading
zeros. One O(n) pass.
*/

class RemoveKDigits {
    public String removeKdigits(String num, int k) {
        StringBuilder stack = new StringBuilder(); // monotonic increasing digit stack
        for (char digit : num.toCharArray()) {
            // While top is bigger than current digit, removing the top makes a smaller number.
            while (k > 0 && stack.length() > 0 && stack.charAt(stack.length() - 1) > digit) {
                stack.deleteCharAt(stack.length() - 1);
                k--;
            }
            stack.append(digit);
        }
        // If we still have removals left, the remaining digits are non-decreasing,
        // so removing from the END gives the smallest result.
        while (k > 0) {
            stack.deleteCharAt(stack.length() - 1);
            k--;
        }
        // Strip leading zeros.
        int i = 0;
        while (i < stack.length() && stack.charAt(i) == '0') i++;
        String res = stack.substring(i);
        return res.isEmpty() ? "0" : res; // empty means the number is zero
    }

    public static void main(String[] args) {
        RemoveKDigits sol = new RemoveKDigits();
        System.out.println(sol.removeKdigits("1432219", 3)); // 1219
        System.out.println(sol.removeKdigits("10200", 1));   // 200
        System.out.println(sol.removeKdigits("10", 2));      // 0
    }
}

/* COMPLEXITY: Time O(n) (each digit pushed/popped once), Space O(n) for the stack.
   TIPS/GOTCHAS: If k > 0 after the pass, trim from the END. Strip leading zeros and return "0"
   for an empty result. Pop only while top > current AND k > 0 (strictly greater keeps stable digits). */
