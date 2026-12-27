/*
Problem 07: Alternating Groups II  [Sliding Window | Medium]
LeetCode: 3208 - https://leetcode.com/problems/alternating-groups-ii/

--- PROBLEM STATEMENT ---
There is a circle of red and blue tiles. You are given an array colors and an integer k.
colors[i] == 0 means tile i is red; colors[i] == 1 means tile i is blue. An alternating group is
every k contiguous tiles in the circle with alternating colors (each tile except the first and
last has a different color from BOTH its left and right neighbors). Since colors is a circle, the
first and last tiles are considered adjacent. Return the number of alternating groups.

Constraints:
  3 <= colors.length <= 10^5
  0 <= colors[i] <= 1
  3 <= k <= colors.length

Worked example:
  Input: colors = [0,1,0,1,0], k = 3
  Output: 3
  Explanation: Windows of length 3 that strictly alternate (wrapping around): there are 3 such groups.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each of the n possible starting tiles (it's a circle, so every index can start a group), walk
forward k tiles using modulo indexing and verify each adjacent pair alternates. Count the starts
whose entire k-length window alternates. Verifying a window is O(k), and there are O(n) starts, so
this is O(n*k) time, O(1) space—too slow when n and k are both large.

--- OPTIMAL (how I'd explain it in an interview) ---
Track the length of the current maximal "alternating run" while walking the circular array. Iterate
i from 1 up to n+k-2 (extending past the end with modulo to handle wrap-around). If colors at i
equals colors at i-1 (two same colors adjacent), the alternating streak breaks, so reset the run
length to 1; otherwise increment it. Once the run length reaches k and we're at index i >= k-1, a
valid alternating group ends here, so count it. This is a sliding-window-style single pass: O(n)
time, O(1) space.
*/

class AlternatingGroupsII {

    public int numberOfAlternatingGroups(int[] colors, int k) {
        int n = colors.length;
        int count = 0;
        int run = 1; // length of the current alternating streak ending at index i

        // Walk one full circle plus (k-1) extra to let windows wrap past the end.
        for (int i = 1; i < n + k - 1; i++) {
            int cur = colors[i % n];
            int prev = colors[(i - 1) % n];

            if (cur == prev) {
                run = 1; // two equal adjacent colors -> alternation broken, restart
            } else {
                run++;   // colors alternate -> extend the streak
            }

            // A streak of length >= k means the window ending here (its last k tiles) alternates.
            // Require i >= k - 1 so the window stays within the extended traversal we set up.
            if (run >= k && i >= k - 1) {
                count++;
            }
        }

        return count;
    }

    public static void main(String[] args) {
        AlternatingGroupsII sol = new AlternatingGroupsII();
        System.out.println(sol.numberOfAlternatingGroups(new int[]{0, 1, 0, 1, 0}, 3));       // 3
        System.out.println(sol.numberOfAlternatingGroups(new int[]{0, 1, 0, 0, 1, 0, 1}, 6)); // 2
        System.out.println(sol.numberOfAlternatingGroups(new int[]{1, 1, 0, 1}, 4));          // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: It's circular—iterate to n+k-1 with modulo indexing. Reset run to 1 (not 0) on a break. */
