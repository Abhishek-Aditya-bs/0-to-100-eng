/*
Problem 74: Find the Length of the Longest Common Prefix  [Arrays & Hashing | Medium]
LeetCode: 3043 - https://leetcode.com/problems/find-the-length-of-the-longest-common-prefix/

--- PROBLEM STATEMENT ---
You are given two arrays of positive integers arr1 and arr2. A prefix of a positive integer is an
integer formed by one or more of its leftmost digits (e.g. 123 is a prefix of 12345). A common
prefix of integers a and b is an integer c that is a prefix of BOTH. Find the length of the longest
common prefix among all pairs (x, y) with x in arr1 and y in arr2. If none exists, return 0.
(Common prefixes between elements of the same array do NOT count.)

Constraints:
  1 <= arr1.length, arr2.length <= 5*10^4,  1 <= arr1[i], arr2[i] <= 10^8.

Example:
  Input:  arr1 = [1,10,100], arr2 = [1000]
  Output: 3
  Explanation: (100,1000) share prefix "100" of length 3, the longest over all pairs.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive method compares every pair (x in arr1, y in arr2) by turning them into strings and counting
their matching leading characters, tracking the global maximum. With both arrays up to 5*10^4 and up
to 9 digits per number, that is O(N*M*D) which is roughly 2.5*10^10 character comparisons — too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute and store EVERY prefix of every number in arr1 inside a HashSet (e.g. for 100 store "1",
"10", "100"). Then for each number in arr2, walk its digits left to right building a growing prefix
string; the longest length at which that prefix still exists in the set is a common prefix with some
arr1 element. Keep the maximum such length across all of arr2. Building prefixes is O(D) per number,
and set lookups are O(D), giving O((N+M)*D) total — linear in the digit count.
*/

import java.util.*;

class FindTheLengthOfTheLongestCommonPrefix {

    static int longestCommonPrefix(int[] arr1, int[] arr2) {
        // Store every prefix of every number in arr1.
        Set<String> prefixes = new HashSet<>();
        for (int x : arr1) {
            String s = Integer.toString(x);
            for (int len = 1; len <= s.length(); len++) {
                prefixes.add(s.substring(0, len)); // "1","10","100",...
            }
        }

        int best = 0;
        for (int y : arr2) {
            String s = Integer.toString(y);
            // Grow the prefix of y one digit at a time; longest still in set is a common prefix.
            for (int len = 1; len <= s.length(); len++) {
                if (prefixes.contains(s.substring(0, len))) {
                    best = Math.max(best, len);
                } else {
                    break; // once a prefix is absent, longer prefixes can't match either
                }
            }
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(longestCommonPrefix(new int[]{1, 10, 100}, new int[]{1000})); // 3
        System.out.println(longestCommonPrefix(new int[]{1, 2, 3}, new int[]{4, 4, 4})); // 0
    }
}

/* COMPLEXITY: Time O((N+M)*D) where D<=9 digits, Space O(N*D).  TIPS/GOTCHAS: Break early when a
   prefix isn't found — longer prefixes of the same number can never match once a shorter one fails. */
