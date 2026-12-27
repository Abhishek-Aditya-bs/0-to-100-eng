/*
Problem 05: 4 Keys Keyboard  [1-D Dynamic Programming | Medium]
LeetCode: 651 - https://leetcode.com/problems/4-keys-keyboard/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Imagine a special keyboard with four keys:
  1) 'A'        : prints one 'A' on the screen.
  2) Ctrl-A     : selects the whole screen.
  3) Ctrl-C     : copies the selection to the clipboard.
  4) Ctrl-V     : pastes the clipboard, appending it after what's on screen.
Given an integer n (the number of key presses allowed), return the maximum number of 'A's
you can print on the screen.
Constraints: 1 <= n <= 50.

Example:
  Input:  n = 7
  Output: 9
  Explanation: A,A,A,Ctrl-A,Ctrl-C,Ctrl-V,Ctrl-V -> 3 then doubled+added -> 9.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive recursion simulates every key choice at each of the n presses (press A, or start a
select/copy/paste sequence), tracking screen count and clipboard. That branches into a huge
search tree, exponential in n. It also redundantly explores partial Ctrl sequences that are
never optimal, so it's far slower than necessary even for n=50.

--- OPTIMAL (how I'd explain it in an interview) ---
Insight: the only useful strategy is "type some A's, then at some earlier point j do
Ctrl-A + Ctrl-C, then spend the remaining presses on Ctrl-V". After breakpoint j we used
2 presses for select+copy, leaving (i - j - 2) pastes; each paste re-adds dp[j], so the
clipboard is pasted (i - j - 1) times total, giving dp[i] = dp[j] * (i - j - 1). We also
allow just pressing 'A' (dp[i] = dp[i-1] + 1). dp[i] = max over j in [1..i-3] of
dp[j]*(i-j-1), versus dp[i-1]+1. O(n^2) time, O(n) space.
*/

class FourKeysKeyboard {

    public int maxA(int n) {
        int[] dp = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            dp[i] = dp[i - 1] + 1; // baseline: just press 'A' once more
            // Try a copy at press j, then paste with remaining presses.
            // (i - j - 1) = number of times the copied block ends up on screen.
            for (int j = 1; j <= i - 3; j++) {
                dp[i] = Math.max(dp[i], dp[j] * (i - j - 1));
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        FourKeysKeyboard s = new FourKeysKeyboard();
        System.out.println(s.maxA(3)); // 3
        System.out.println(s.maxA(7)); // 9
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: The "+(i-j-1)" multiplier counts pastes correctly: 2 presses are consumed
   by Ctrl-A and Ctrl-C, so a block at j gets (i-j-2) pastes PLUS the original copy already
   on screen = (i-j-1) total copies. j must leave room for select+copy+>=1 paste. */
