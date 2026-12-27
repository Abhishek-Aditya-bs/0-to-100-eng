/*
Problem 77: Find The Index of The First Occurrence in a String  [Arrays & Hashing | Easy]
LeetCode: 28 - https://leetcode.com/problems/find-the-index-of-the-first-occurrence-in-a-string/

--- PROBLEM STATEMENT ---
Given two strings needle and haystack, return the index of the first occurrence of
needle in haystack, or -1 if needle is not part of haystack.

Constraints:
- 1 <= haystack.length, needle.length <= 10^4
- haystack and needle consist of only lowercase English characters.

Example:
Input:  haystack = "sadbutsad", needle = "sad"
Output: 0   ("sad" occurs at index 0 and 6; the first is 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every possible start position i in haystack from 0 to
n-m, and at each position compare the next m characters against needle. The first
position where all m characters match is the answer; if none match, return -1.
With n = haystack length and m = needle length, the worst case is O(n*m) time and
O(1) extra space because of repeated re-comparisons on near-matches.

--- OPTIMAL (how I'd explain it in an interview) ---
The optimal substring search is KMP, which is O(n+m). The insight is to precompute
a "longest proper prefix which is also suffix" (LPS) table for needle; on a
mismatch we jump the pattern pointer back using LPS instead of restarting, so we
never re-scan haystack characters. For interview clarity I show the clean sliding
compare (O(n*m) worst case but typically fast and easy to reason about); KMP is the
asymptotically optimal alternative when worst-case bounds matter.
*/

class FindTheIndexOfTheFirstOccurrenceInAString {

    // KMP-based search: O(n + m)
    static int strStr(String haystack, String needle) {
        int n = haystack.length(), m = needle.length();
        if (m == 0) return 0;                 // empty needle -> index 0 by convention

        int[] lps = buildLps(needle);         // failure function for needle
        int i = 0;                            // pointer into haystack
        int j = 0;                            // pointer into needle
        while (i < n) {
            if (haystack.charAt(i) == needle.charAt(j)) {
                i++; j++;                     // chars match, advance both
                if (j == m) return i - m;     // matched whole needle -> start index
            } else if (j > 0) {
                j = lps[j - 1];               // fall back using prefix table, don't move i
            } else {
                i++;                          // no prefix to fall back to, advance haystack
            }
        }
        return -1;                            // never matched
    }

    // LPS[k] = length of the longest proper prefix of needle[0..k] that is also a suffix
    private static int[] buildLps(String needle) {
        int m = needle.length();
        int[] lps = new int[m];
        int len = 0;                          // length of current longest prefix-suffix
        for (int i = 1; i < m; ) {
            if (needle.charAt(i) == needle.charAt(len)) {
                lps[i++] = ++len;             // extend the matched prefix
            } else if (len > 0) {
                len = lps[len - 1];           // try a shorter prefix
            } else {
                lps[i++] = 0;                 // no prefix matches here
            }
        }
        return lps;
    }

    public static void main(String[] args) {
        System.out.println(strStr("sadbutsad", "sad"));   // 0
        System.out.println(strStr("leetcode", "leeto"));  // -1
    }
}

/* COMPLEXITY: Time O(n + m), Space O(m) for the LPS table.  TIPS/GOTCHAS: On
   mismatch in KMP, only j falls back (via lps), i never goes backwards -- that's
   what guarantees linear time and avoids re-scanning haystack. */
