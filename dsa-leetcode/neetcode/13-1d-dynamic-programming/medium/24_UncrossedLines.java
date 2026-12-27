/*
Problem 24: Uncrossed Lines  [1-D Dynamic Programming | Medium]
LeetCode: 1035 - https://leetcode.com/problems/uncrossed-lines/

--- PROBLEM STATEMENT ---
Given two integer arrays nums1 and nums2 written on two horizontal lines, you may draw a
connecting line between nums1[i] and nums2[j] iff nums1[i] == nums2[j]. The connecting lines
must not cross: any two lines must keep the same left-to-right order on both rows (i.e. if you
connect i->j you cannot later connect a larger i to a smaller j). Each number is used by at
most one line. Return the maximum number of connecting lines you can draw.
Constraints: 1 <= nums1.length, nums2.length <= 500, 1 <= nums[i] <= 2000.
Example: nums1 = [1,4,2], nums2 = [1,2,4]  ->  Output: 2  (connect the 1s and the 4s, or 1s and 2s)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every subset of equal-valued (i,j) pairs and keep the largest subset whose pairs are all
mutually non-crossing (a chain where both indices strictly increase together). The number of
candidate pairs can be O(n*m) and enumerating subsets is exponential, so this is intractable.

--- OPTIMAL (how I'd explain it in an interview) ---
Non-crossing matched pairs with both indices increasing is exactly the Longest Common
Subsequence problem. dp[i][j] = max lines using the first i of nums1 and first j of nums2. If
nums1[i-1] == nums2[j-1] we can draw a line: dp[i][j] = dp[i-1][j-1] + 1. Otherwise we skip one
element: dp[i][j] = max(dp[i-1][j], dp[i][j-1]). Answer is dp[n][m]. O(n*m) time; rolling rows
reduce space to O(min(n,m)).
*/

class UncrossedLines {
    public int maxUncrossedLines(int[] nums1, int[] nums2) {
        int n = nums1.length, m = nums2.length;
        int[][] dp = new int[n + 1][m + 1];          // dp[i][j] = LCS of nums1[0..i), nums2[0..j)
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                if (nums1[i - 1] == nums2[j - 1]) {
                    dp[i][j] = dp[i - 1][j - 1] + 1; // match -> draw a line, extend diagonal
                } else {
                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]); // skip one side
                }
            }
        }
        return dp[n][m];
    }

    public static void main(String[] args) {
        UncrossedLines s = new UncrossedLines();
        System.out.println(s.maxUncrossedLines(new int[]{1,4,2}, new int[]{1,2,4}));       // 2
        System.out.println(s.maxUncrossedLines(new int[]{2,5,1,2,5}, new int[]{10,5,2,1,5,2})); // 3
    }
}

/* COMPLEXITY: Time O(n*m), Space O(n*m) (can be reduced to O(min(n,m))).
   TIPS/GOTCHAS: Recognize this IS the LCS problem in disguise; that recognition is the whole
   point of the question. Indices are 1-based in dp; nums are 0-based, hence the -1 offsets. */
