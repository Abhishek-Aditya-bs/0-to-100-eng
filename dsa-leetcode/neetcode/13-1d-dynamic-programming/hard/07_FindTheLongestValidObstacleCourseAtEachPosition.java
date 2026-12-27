/*
Problem 07: Find the Longest Valid Obstacle Course at Each Position  [1-D Dynamic Programming | Hard]
LeetCode: 1964 - https://leetcode.com/problems/find-the-longest-valid-obstacle-course-at-each-position/

--- PROBLEM STATEMENT ---
You are given obstacles, an array of heights. For each position i (0-indexed) you must build an
obstacle course using a SUBSEQUENCE of obstacles[0..i] that (a) always includes obstacle i as the
last element, and (b) is non-decreasing in height. Return an array ans where ans[i] is the length
of the LONGEST such course ending exactly at index i.

Constraints:
  - n == obstacles.length, 1 <= n <= 10^5
  - 1 <= obstacles[i] <= 10^7

Example:
  Input: obstacles = [1,2,3,2]
  Output: [1,2,3,3]
  (At i=3 height 2: longest non-decreasing subsequence ending there is [1,2,2], length 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is, for each index i, to compute the longest non-decreasing subsequence ending
at i by looking back at every earlier index j with obstacles[j] <= obstacles[i] and taking the
best ans[j] + 1. This is the standard O(n^2) longest non-decreasing subsequence DP. With n up to
10^5 that's ~10^10 operations and times out, though it is straightforward and correct.

--- OPTIMAL (how I'd explain it in an interview) ---
This is "length of LIS ending at each index", with non-decreasing (so we allow equal heights).
Maintain a patience-sorting "tails" array where tails[k] is the smallest possible tail of a valid
course of length k+1. For each obstacle h, binary-search for the first tail STRICTLY GREATER than h
(upper_bound) - that position's index+1 is the longest non-decreasing course ending at this
obstacle; replace tails at that position with h (or append if it extends the longest). Recording
that length per element gives the answer in O(n log n).
*/

class FindTheLongestValidObstacleCourseAtEachPosition {
    public int[] longestObstacleCourseAtEachPosition(int[] obstacles) {
        int n = obstacles.length;
        int[] ans = new int[n];
        int[] tails = new int[n]; // tails[k] = smallest tail height for a course of length k+1
        int len = 0;

        for (int i = 0; i < n; i++) {
            int h = obstacles[i];
            // upper_bound: first tail STRICTLY greater than h (non-decreasing allows equals).
            int lo = 0, hi = len;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tails[mid] <= h) lo = mid + 1; // h can sit after this tail
                else hi = mid;
            }
            tails[lo] = h;          // place h, keeping tails minimal at this length
            if (lo == len) len++;   // extended the overall longest course
            ans[i] = lo + 1;        // length of longest non-decreasing course ending here
        }
        return ans;
    }

    public static void main(String[] args) {
        FindTheLongestValidObstacleCourseAtEachPosition s =
                new FindTheLongestValidObstacleCourseAtEachPosition();
        print(s.longestObstacleCourseAtEachPosition(new int[]{1,2,3,2}));     // [1,2,3,3]
        print(s.longestObstacleCourseAtEachPosition(new int[]{2,2,1}));       // [1,2,1]
        print(s.longestObstacleCourseAtEachPosition(new int[]{3,1,5,6,4,2})); // [1,1,2,3,2,2]
    }

    private static void print(int[] a) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < a.length; i++) sb.append(a[i]).append(i + 1 < a.length ? "," : "");
        System.out.println(sb.append("]"));
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Non-decreasing => use UPPER bound (tails[mid] <= h), unlike strict LIS which uses
   lower bound. ans[i] is the binary-search insertion index + 1, captured per element, NOT the
   final overall LIS length. */
