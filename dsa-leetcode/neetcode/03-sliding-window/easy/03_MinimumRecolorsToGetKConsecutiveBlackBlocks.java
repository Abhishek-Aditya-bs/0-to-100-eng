/*
Problem 03: Minimum Recolors to Get K Consecutive Black Blocks  [Sliding Window | Easy]
LeetCode: 2379 - https://leetcode.com/problems/minimum-recolors-to-get-k-consecutive-black-blocks/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string blocks of length n where blocks[i] is either
'W' (white) or 'B' (black). You are also given an integer k, the desired number
of consecutive black blocks. In one operation you may recolor a white block to a
black block. Return the minimum number of operations needed so that there is at
least one occurrence of k consecutive black blocks.

Key constraints:
  - n == blocks.length, 1 <= n <= 100
  - blocks[i] is 'W' or 'B'
  - 1 <= k <= n

Example:
  Input:  blocks = "WBBWWBBWBW", k = 7
  Output: 3   (recolor indices 0,3,4 -> "BBBBBBBWBW" has 7 consecutive 'B')

  Input:  blocks = "WBWBBBW", k = 2
  Output: 0   (two consecutive 'B' already exist)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index i from 0 to n-k, look at the window blocks[i..i+k-1] and
count how many 'W' it contains, since each white block in that window must be
recolored. Track the minimum white count across all windows; that minimum is the
answer. Recounting each window from scratch is O(n*k) time and O(1) space, which
is fine for n <= 100 but wasteful because adjacent windows overlap heavily.

--- OPTIMAL (how I'd explain it in an interview) ---
Recoloring a length-k segment to all black costs exactly the number of white
blocks inside it, so I want the length-k window with the fewest 'W'. Use a fixed
size sliding window: count whites in the first k blocks, then slide one step at a
time, adding the entering block and removing the leaving block in O(1). Track the
minimum white count over all windows. This is O(n) time, O(1) space.
*/

class MinimumRecolorsToGetKConsecutiveBlackBlocks {

    public int minimumRecolors(String blocks, int k) {
        int whites = 0;
        // Count whites in the first window [0, k-1].
        for (int i = 0; i < k; i++) {
            if (blocks.charAt(i) == 'W') whites++;
        }
        int minWhites = whites; // best (fewest recolors) so far

        // Slide the window one step to the right at a time.
        for (int i = k; i < blocks.length(); i++) {
            if (blocks.charAt(i) == 'W') whites++;       // new block entering the window
            if (blocks.charAt(i - k) == 'W') whites--;   // old block leaving the window
            minWhites = Math.min(minWhites, whites);
        }
        return minWhites;
    }

    public static void main(String[] args) {
        MinimumRecolorsToGetKConsecutiveBlackBlocks sol =
                new MinimumRecolorsToGetKConsecutiveBlackBlocks();

        System.out.println(sol.minimumRecolors("WBBWWBBWBW", 7)); // 3
        System.out.println(sol.minimumRecolors("WBWBBBW", 2));    // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Answer = fewest whites in any length-k window (each white = one recolor).
   Initialize minWhites from the FIRST window before sliding, else you can miss the optimal start. */
