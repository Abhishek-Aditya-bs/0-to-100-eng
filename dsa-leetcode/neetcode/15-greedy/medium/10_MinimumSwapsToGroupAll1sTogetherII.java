/*
Problem 10: Minimum Swaps to Group All 1's Together II  [Greedy | Medium]
LeetCode: 2134 - https://leetcode.com/problems/minimum-swaps-to-group-all-1s-together-ii/

--- PROBLEM STATEMENT ---
A swap exchanges the values at two DISTINCT positions. A binary CIRCULAR array nums is
grouped if all the 1's are contiguous (wrapping around the ends is allowed). Return the
minimum number of swaps to group all 1's together at any location in the circular array.
Constraints: 1 <= nums.length <= 10^5, nums[i] in {0,1}.
Example:
  Input:  nums = [0,1,1,1,0,0,1,1,0]
  Output: 2   (a window of width 5 that already holds the most 1's needs only 2 swaps)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Let k = total number of 1's. The grouped result occupies some contiguous window of width k.
Try every possible window start (n of them, circular), and for each count the 0's inside that
window (each 0 needs one swap to bring in a 1 from outside). Counting per window from scratch
is O(k) each, so O(n*k) overall, which is too slow when both are large (up to 10^5).

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the target window width to k = count of 1's. Any window of width k that ends up all-1's
requires swaps equal to the number of 0's inside it, so we want the window containing the
MAXIMUM number of 1's; the answer is k - maxOnes. Use a fixed-size sliding window of width k
over a circular array by iterating i from 0..n-1 and indexing with modulo (i % n) for up to
2n-ish steps, maintaining the count of 1's in the window. Track the max ones over all windows.
This is O(n) time, O(1) space. Edge cases: k == 0 or k == n -> 0 swaps.
*/

class MinimumSwapsToGroupAll1sTogetherII {

    public int minSwaps(int[] nums) {
        int n = nums.length;
        int k = 0;                         // total number of 1's = target window width
        for (int v : nums) k += v;
        if (k == 0 || k == n) return 0;    // already grouped (none, or all)

        // Build the count of 1's in the first window [0, k-1].
        int onesInWindow = 0;
        for (int i = 0; i < k; i++) onesInWindow += nums[i];

        int maxOnes = onesInWindow;
        // Slide a width-k window around the circle; use modulo for the wrap-around index.
        for (int i = 1; i < n; i++) {
            onesInWindow -= nums[i - 1];          // element leaving the window
            onesInWindow += nums[(i + k - 1) % n]; // element entering (may wrap)
            maxOnes = Math.max(maxOnes, onesInWindow);
        }
        // The best window already holds maxOnes ones; the remaining slots (zeros) need swaps.
        return k - maxOnes;
    }

    public static void main(String[] args) {
        MinimumSwapsToGroupAll1sTogetherII sol = new MinimumSwapsToGroupAll1sTogetherII();
        System.out.println(sol.minSwaps(new int[]{0, 1, 1, 1, 0, 0, 1, 1, 0})); // 2
        System.out.println(sol.minSwaps(new int[]{0, 1, 1, 1, 0, 0, 1, 1, 1, 0, 1, 0, 0, 1, 1, 1, 0, 0, 1, 1, 1, 0, 0, 0})); // 7
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Window width = total 1's; answer = k - maxOnesInAnyWindow. Handle the circular
   wrap with modulo indexing, and short-circuit when k is 0 or n. */
