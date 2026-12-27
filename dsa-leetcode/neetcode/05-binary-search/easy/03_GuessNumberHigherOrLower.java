/*
Problem 03: Guess Number Higher Or Lower  [Binary Search | Easy]
LeetCode: 374 - https://leetcode.com/problems/guess-number-higher-or-lower/

--- PROBLEM STATEMENT ---
We are playing the Guess Game. I pick a number from 1 to n; you guess it. Each time
you guess wrong, I tell you whether the number I picked is higher or lower than your
guess. You call a predefined API int guess(int num) which returns:
  -1  -> your guess is higher than the picked number (the pick is lower)
   1  -> your guess is lower than the picked number (the pick is higher)
   0  -> your guess equals the picked number (correct).
Return the number that was picked.

Constraints:
  1 <= n <= 2^31 - 1
  1 <= pick <= n

Example:
  Input:  n = 10, pick = 6
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to call guess(i) for i from 1 to n until it returns 0. This
works but makes up to n API calls, i.e. O(n) time, which is far too slow when n can
be up to ~2.1 billion. It uses O(1) space but completely ignores the directional
hint (higher/lower) that the API gives back on every wrong guess.

--- OPTIMAL (how I'd explain it in an interview) ---
The higher/lower feedback lets me binary search over the range [1, n]. I guess the
midpoint; if guess(mid) == 0 I'm done, if it returns 1 the pick is higher so I move
right (lo = mid + 1), and if it returns -1 the pick is lower so I move left (hi = mid - 1).
Each call halves the range, giving O(log n) calls. The only gotcha is overflow: since
n can be near Integer.MAX_VALUE, compute mid as lo + (hi - lo) / 2.
*/

class GuessNumberHigherOrLower {

    // The picked number is stored here only to simulate the hidden guess() API for testing.
    private int pick;

    // Provided by LeetCode at runtime. Returns -1 / 1 / 0 as described above.
    private int guess(int num) {
        if (num > pick) return -1;   // our guess is too high
        if (num < pick) return 1;    // our guess is too low
        return 0;                    // correct
    }

    public int guessNumber(int n) {
        int lo = 1;                          // smallest candidate
        int hi = n;                          // largest candidate

        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;    // overflow-safe midpoint (n can be ~2^31)
            int res = guess(mid);            // ask the API for a hint
            if (res == 0) {                  // exact match
                return mid;
            } else if (res == 1) {           // pick is higher -> search right half
                lo = mid + 1;
            } else {                         // res == -1: pick is lower -> search left half
                hi = mid - 1;
            }
        }
        return -1;                           // unreachable given a valid pick
    }

    public static void main(String[] args) {
        GuessNumberHigherOrLower sol = new GuessNumberHigherOrLower();
        sol.pick = 6;
        System.out.println(sol.guessNumber(10)); // 6

        sol.pick = 1;
        System.out.println(sol.guessNumber(1));  // 1
    }
}

/* COMPLEXITY: Time O(log n) API calls, Space O(1).
   TIPS/GOTCHAS: n may be near Integer.MAX_VALUE, so use lo + (hi - lo)/2; mind the API's sign convention (1 means pick is higher). */
