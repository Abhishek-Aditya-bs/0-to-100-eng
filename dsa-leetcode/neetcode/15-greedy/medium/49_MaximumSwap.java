/*
Problem 49: Maximum Swap  [Greedy | Medium]
LeetCode: 670 - https://leetcode.com/problems/maximum-swap/

--- PROBLEM STATEMENT ---
You are given a non-negative integer `num`. You may swap two digits AT MOST once (you can also
choose not to swap). Return the maximum valued number you can get.
Constraints: 0 <= num <= 10^8.
Example: Input num = 2736 -> Output 7236  (swap the 2 and the 7). Input 9973 -> 9973 (no swap helps).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every pair of digit positions (i, j), swap them, parse the resulting number, and keep the
maximum. With d digits that's O(d^2) swaps and O(d) per comparison, so O(d^3) (or O(d^2) parsing
cleverly). Since d <= 9 here it works, but it's wasteful and doesn't show the greedy structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Convert to a digit array. Precompute, for each position, the index of the LARGEST digit at or to
its right (rightmost on ties so the swap pushes a big digit as far left as possible). Then scan
left to right: at the first position where the max-to-the-right digit is strictly greater than the
current digit, swap them and we're done — that single swap yields the maximum because improving the
most significant differing digit dominates. O(d) time, O(d) space.
*/

class MaximumSwap {
    static int maximumSwap(int num) {
        char[] digits = Integer.toString(num).toCharArray();
        int n = digits.length;

        // maxRight[i] = index of the largest digit in digits[i..n-1] (rightmost on ties)
        int[] maxRight = new int[n];
        maxRight[n - 1] = n - 1;
        for (int i = n - 2; i >= 0; i--) {
            // pick current i if it's strictly greater, otherwise inherit the best to the right
            maxRight[i] = (digits[i] > digits[maxRight[i + 1]]) ? i : maxRight[i + 1];
        }

        // find the leftmost position that can be improved by swapping in a bigger digit
        for (int i = 0; i < n; i++) {
            int best = maxRight[i];
            if (digits[best] > digits[i]) {     // a strictly larger digit exists to the right
                char t = digits[i]; digits[i] = digits[best]; digits[best] = t; // single swap
                break;                           // at most one swap allowed -> stop
            }
        }
        return Integer.parseInt(new String(digits));
    }

    public static void main(String[] args) {
        System.out.println(maximumSwap(2736)); // 7236
        System.out.println(maximumSwap(9973)); // 9973
        System.out.println(maximumSwap(1993)); // 9913
    }
}

/* COMPLEXITY: Time O(d), Space O(d) where d = number of digits.
   TIPS/GOTCHAS: On ties pick the RIGHTMOST max index (so e.g. 1993 -> swap leading 1 with the
   later 9 giving 9913, not 9193). Swap at the FIRST improvable position only; strictly-greater
   check avoids a pointless equal swap. */
