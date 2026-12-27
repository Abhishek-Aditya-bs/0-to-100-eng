/*
Problem 03: Minimum Number of K Consecutive Bit Flips  [Greedy | Hard]
LeetCode: 995 - https://leetcode.com/problems/minimum-number-of-k-consecutive-bit-flips/

--- PROBLEM STATEMENT ---
You are given a binary array nums and an integer k. A k-bit flip chooses a
contiguous subarray of length exactly k and flips every bit in it (0->1, 1->0).
Return the MINIMUM number of k-bit flips required to make the array all 1s, or
-1 if it is impossible.

Constraints: 1 <= nums.length <= 10^5 ; 1 <= k <= nums.length ; nums[i] in {0,1}.

Example:
  Input:  nums = [0,0,0,1,0,1,1,0], k = 3
  Output: 3
  Flip [0,0,0]->[1,1,1] ; flip indices 4..6 ; flip indices 5..7 -> all ones.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Greedily scan left to right; whenever you see a 0 at index i, you MUST flip the
window starting at i (it's the only remaining way to fix that 0). To apply a
flip naively you iterate over all k positions and toggle them, then continue.
Each flip costs O(k) and there can be O(n) flips, so this is O(n*k) time, which
is up to 10^10 for the limits—correct logic but too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Same greedy decision (a 0 at i forces a flip starting at i, else it's
unreachable), but apply flips with a difference array / sliding window so each
flip is O(1) instead of O(k). Track the running parity of flips currently
covering index i. The effective bit at i is nums[i] XOR (flips active here % 2).
If that effective bit is 0, start a new flip at i — but only if i + k <= n;
otherwise return -1. Record where each flip's effect ends (at i+k) so we can
decrement the active count as the window slides past. O(n) time, O(1) extra
space (besides a small flip-marker array).
*/

class MinimumNumberOfKConsecutiveBitFlips {
    public int minKBitFlips(int[] nums, int k) {
        int n = nums.length;
        int[] flipEndsAt = new int[n + 1]; // flipEndsAt[i] = #flips whose effect ends at i
        int activeFlips = 0;               // flips currently covering current index (running parity)
        int total = 0;

        for (int i = 0; i < n; i++) {
            // A flip started at i-k stops affecting index i now.
            activeFlips -= flipEndsAt[i];

            // Effective value at i: original XOR (number of active flips mod 2).
            if (((nums[i] + activeFlips) & 1) == 0) {
                // Bit is currently 0 -> must flip a window starting at i.
                if (i + k > n) return -1; // window would exceed the array
                total++;
                activeFlips++;            // this flip now covers index i onward
                flipEndsAt[i + k]++;      // and stops affecting indices >= i+k
            }
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumNumberOfKConsecutiveBitFlips s = new MinimumNumberOfKConsecutiveBitFlips();
        System.out.println(s.minKBitFlips(new int[]{0, 0, 0, 1, 0, 1, 1, 0}, 3)); // 3
        System.out.println(s.minKBitFlips(new int[]{1, 1, 0}, 2));                // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (the flip-end marker array).
   TIPS/GOTCHAS: Track flip parity with a difference array—never re-flip k bits
   per operation. The greedy "flip on first uncovered 0" is forced and optimal. */
