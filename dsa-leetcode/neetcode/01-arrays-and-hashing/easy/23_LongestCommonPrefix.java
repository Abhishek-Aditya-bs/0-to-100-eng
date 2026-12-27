/*
Problem 23: Longest Common Prefix  [Arrays & Hashing | Easy]
LeetCode: 14 - https://leetcode.com/problems/longest-common-prefix/

--- PROBLEM STATEMENT ---
Write a function to find the longest common prefix string amongst an array of strings.
If there is no common prefix, return an empty string "".

Constraints:
  - 1 <= strs.length <= 200
  - 0 <= strs[i].length <= 200
  - strs[i] consists of only lowercase English letters.

Example:
  Input:  strs = ["flower", "flow", "flight"]
  Output: "fl"
  Explanation: All three share the prefix "fl"; "flo" fails because "flight" has 'i' at
  index 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea is to take the first string as a candidate prefix and, for each other
string, repeatedly chop a character off the end of the candidate until that other string
starts with it. Doing this string-by-string works but conceptually rescans the prefix
many times. In the worst case it's O(S) where S is the sum of all characters, with O(1)
extra space, but it's clumsier than the vertical scan below.

--- OPTIMAL (how I'd explain it in an interview) ---
The cleanest approach is a "vertical scan": fix a character position c, then check that
every string has the same character at c. I walk c from 0 upward using the first string
as the reference; the moment a string is shorter than c or differs at position c, I stop
and return the prefix taken up to c. This touches each character at most once until the
first mismatch, giving O(S) worst-case time and O(1) extra space.
*/

class LongestCommonPrefix {

    public String longestCommonPrefix(String[] strs) {
        if (strs.length == 0) return ""; // defensive: no strings means no prefix

        // Use the first string as the reference; the prefix can't be longer than it.
        for (int c = 0; c < strs[0].length(); c++) {
            char ref = strs[0].charAt(c); // candidate character at this column

            // Compare this column against every other string.
            for (int i = 1; i < strs.length; i++) {
                // Mismatch if we ran past a shorter string OR characters differ.
                if (c == strs[i].length() || strs[i].charAt(c) != ref) {
                    return strs[0].substring(0, c); // prefix is everything before column c
                }
            }
        }

        // No mismatch found: the whole first string is the common prefix.
        return strs[0];
    }

    public static void main(String[] args) {
        LongestCommonPrefix s = new LongestCommonPrefix();
        System.out.println(s.longestCommonPrefix(new String[]{"flower", "flow", "flight"})); // "fl"
        System.out.println(s.longestCommonPrefix(new String[]{"dog", "racecar", "car"}));    // ""
    }
}

/* COMPLEXITY: Time O(S) where S = total characters, Space O(1).  TIPS/GOTCHAS: Check the
   "ran past a shorter string" case (c == length) before charAt to avoid out-of-bounds. */
