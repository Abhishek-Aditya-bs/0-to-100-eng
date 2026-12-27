/*
Problem 11: Longest Turbulent Subarray  [Greedy | Medium]
LeetCode: 978 - https://leetcode.com/problems/longest-turbulent-subarray/

--- PROBLEM STATEMENT ---
Given an integer array arr, return the length of the maximum size turbulent subarray of arr.
A subarray is turbulent if the comparison sign flips between each adjacent pair of elements:
for indices i..j, arr[k] > arr[k+1] when k is odd and arr[k] < arr[k+1] when k is even, OR
arr[k] > arr[k+1] when k is even and arr[k] < arr[k+1] when k is odd. In short, the inequality
direction must strictly alternate (no equal adjacent elements allowed inside the window).
Constraints: 1 <= arr.length <= 4*10^4, 0 <= arr[i] <= 10^9.
Example: Input arr = [9,4,2,10,7,8,8,1,9]  Output: 5  (subarray [4,2,10,7,8] alternates < > < >).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every possible subarray (O(n^2) pairs of start/end) and for each one walk through it checking
that the comparison sign strictly alternates. Keep the maximum valid length. Each validity check is
O(n), so total time is O(n^3); we can shave it to O(n^2) by extending one endpoint at a time, but it
is still quadratic and wasteful because we re-examine the same comparisons repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
One linear pass with a sliding window. Track two running lengths: `up` = length of a turbulent run
ending here where the last comparison was arr[i-1] < arr[i], and `down` = length where the last was
arr[i-1] > arr[i]. If arr[i] > arr[i-1], the current element can extend a run that previously went
down, so up = down + 1 and down resets to 1. If arr[i] < arr[i-1], symmetrically down = up + 1, up = 1.
If equal, both reset to 1. The answer is the max of up/down seen. Time O(n), space O(1).
*/

class LongestTurbulentSubarray {
    public int maxTurbulenceSize(int[] arr) {
        int n = arr.length;
        int best = 1;          // a single element is trivially turbulent
        int up = 1, down = 1;  // run lengths ending at current index
        for (int i = 1; i < n; i++) {
            if (arr[i] > arr[i - 1]) {
                up = down + 1;   // extend a previously-descending run by going up
                down = 1;        // an ascending step breaks any descending run
            } else if (arr[i] < arr[i - 1]) {
                down = up + 1;   // extend a previously-ascending run by going down
                up = 1;
            } else {
                up = 1;          // equal neighbours kill the turbulence; restart
                down = 1;
            }
            best = Math.max(best, Math.max(up, down));
        }
        return best;
    }

    public static void main(String[] args) {
        LongestTurbulentSubarray s = new LongestTurbulentSubarray();
        System.out.println(s.maxTurbulenceSize(new int[]{9, 4, 2, 10, 7, 8, 8, 1, 9})); // 5
        System.out.println(s.maxTurbulenceSize(new int[]{4, 8, 12, 16}));               // 2
        System.out.println(s.maxTurbulenceSize(new int[]{100}));                        // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Reset BOTH counters to 1 on equal neighbours; a lone element counts as length 1, so start best at 1. */
