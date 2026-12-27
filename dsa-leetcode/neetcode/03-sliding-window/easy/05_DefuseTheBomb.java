/*
Problem 05: Defuse the Bomb  [Sliding Window | Easy]
LeetCode: 1652 - https://leetcode.com/problems/defuse-the-bomb/

--- PROBLEM STATEMENT ---
You have a bomb to defuse. You are given a circular array code of length n and a
key k. To decrypt the code you must replace every number simultaneously:
  - If k > 0, replace code[i] with the sum of the NEXT k numbers.
  - If k < 0, replace code[i] with the sum of the PREVIOUS |k| numbers.
  - If k == 0, replace code[i] with 0.
Because the array is circular, the element after code[n-1] is code[0], and the
element before code[0] is code[n-1]. Return the decrypted code.

Key constraints:
  - n == code.length, 1 <= n <= 100
  - 1 <= code[i] <= 100
  - -(n - 1) <= k <= n - 1

Example:
  Input:  code = [5,7,1,4], k = 3
  Output: [12,10,16,13]   ([7+1+4, 1+4+5, 4+5+7, 5+7+1], wrapping around)

  Input:  code = [1,2,3,4], k = 0
  Output: [0,0,0,0]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each index i, start a separate loop that walks |k| steps either forward
(k > 0) or backward (k < 0), using modulo to wrap around the circular array, and
accumulate the sum into result[i]. If k == 0 just write 0. This is straightforward
and correct but recomputes overlapping sums independently for every index, giving
O(n * |k|) time (up to O(n^2)) and O(n) space for the output.

--- OPTIMAL (how I'd explain it in an interview) ---
Since each answer is the sum of a contiguous (circular) window of fixed size |k|,
use a sliding window so successive sums update in O(1). For k > 0, the first
window for index 0 covers code[1..k]; for k < 0 it covers the |k| elements ending
at index n-1. Compute that initial window sum once, then for each next index add
the new element entering the window and subtract the one leaving, all with modulo
indexing to wrap around. That makes the whole pass O(n) time with O(n) output.
Given n <= 100, the O(n*|k|) version is also acceptable, but the window is cleaner.
*/

import java.util.Arrays;

class DefuseTheBomb {

    public int[] decrypt(int[] code, int k) {
        int n = code.length;
        int[] res = new int[n]; // defaults to all zeros -> handles k == 0 directly

        if (k == 0) return res;

        // Define the window [lo, hi] (inclusive) used for index 0, then it shifts
        // by +1 for each subsequent index. Indices are taken modulo n (circular).
        int lo, hi;
        if (k > 0) {
            lo = 1;      // sum of next k -> starts just after index 0
            hi = k;      // ... through index k
        } else {
            lo = n + k;  // sum of previous |k| -> the |k| elements ending at n-1
            hi = n - 1;
        }

        // Initial window sum for index 0.
        int sum = 0;
        for (int i = lo; i <= hi; i++) {
            sum += code[i % n];
        }
        res[0] = sum;

        // Slide the window across the remaining indices.
        for (int i = 1; i < n; i++) {
            // The window for index i is the index-(i-1) window shifted right by one:
            // remove the element that leaves (old lo) and add the one that enters (new hi).
            sum -= code[(lo + i - 1) % n]; // element leaving the window
            sum += code[(hi + i) % n];     // element entering the window
            res[i] = sum;
        }
        return res;
    }

    public static void main(String[] args) {
        DefuseTheBomb sol = new DefuseTheBomb();

        System.out.println(Arrays.toString(sol.decrypt(new int[]{5, 7, 1, 4}, 3)));  // [12, 10, 16, 13]
        System.out.println(Arrays.toString(sol.decrypt(new int[]{1, 2, 3, 4}, 0)));  // [0, 0, 0, 0]
        System.out.println(Arrays.toString(sol.decrypt(new int[]{2, 4, 9, 3}, -2))); // [12, 5, 6, 13]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output (O(1) extra).
   TIPS/GOTCHAS: k==0 returns all zeros (default int[]). Always take indices % n to wrap the circle.
   For k<0 the window starts at n+k (e.g. n=4,k=-2 -> lo=2). The window NEVER includes code[i] itself. */
