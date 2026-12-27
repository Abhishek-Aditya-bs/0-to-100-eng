/*
Problem 51: Check if a String Contains all Binary Codes of Size K  [Arrays & Hashing | Medium]
LeetCode: 1461 - https://leetcode.com/problems/check-if-a-string-contains-all-binary-codes-of-size-k/

--- PROBLEM STATEMENT ---
Given a binary string s and an integer k, return true if every binary code of
length k is a substring of s. Otherwise, return false.
There are exactly 2^k distinct binary codes of length k (e.g. for k=2: 00,01,10,11).

Constraints:
  1 <= s.length <= 5 * 10^5
  s[i] is '0' or '1'
  1 <= k <= 20

Example:
  Input:  s = "00110110", k = 2
  Output: true
  (The substrings of length 2 are "00","01","11","10" -> all four 2-bit codes present.)

  Input:  s = "0110", k = 2
  Output: false   ("00" is missing)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all 2^k possible binary codes as strings, and for each one call
s.contains(code) (or scan s) to check presence. There are 2^k codes and each
search costs up to O(n*k), so the total is O(2^k * n * k) which is far too slow
for large n. It also wastes work because the substrings of s overlap heavily.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: there are at most n-k+1 substrings of length k in s. If that
count is smaller than 2^k, we can immediately return false. Otherwise, slide a
window of size k across s, convert each window to its integer value using a
rolling hash (shift left, drop the high bit with a mask, OR in the new bit),
and add each value to a HashSet. If the set ends up with all 2^k distinct
values, return true. This is O(n) time, treating k <= 20 as constant.
*/

import java.util.HashSet;
import java.util.Set;

class CheckIfAStringContainsAllBinaryCodesOfSizeK {

    public boolean hasAllCodes(String s, int k) {
        int need = 1 << k;                 // total codes required = 2^k
        // If there aren't even enough length-k windows, impossible.
        if (s.length() - k + 1 < need) return false;

        Set<Integer> seen = new HashSet<>();
        int mask = need - 1;               // k low bits set, used to drop the high bit
        int cur = 0;                       // rolling integer value of current window

        for (int i = 0; i < s.length(); i++) {
            // Shift left, add new bit, then keep only the lowest k bits.
            cur = ((cur << 1) | (s.charAt(i) - '0')) & mask;
            // Once we have consumed at least k chars, current window is valid.
            if (i >= k - 1) {
                seen.add(cur);
                if (seen.size() == need) return true; // early exit: all codes found
            }
        }
        return seen.size() == need;
    }

    public static void main(String[] args) {
        CheckIfAStringContainsAllBinaryCodesOfSizeK sol = new CheckIfAStringContainsAllBinaryCodesOfSizeK();
        System.out.println(sol.hasAllCodes("00110110", 2)); // true
        System.out.println(sol.hasAllCodes("0110", 2));      // false
    }
}

/* COMPLEXITY: Time O(n) (k <= 20 treated as constant), Space O(2^k).
   TIPS/GOTCHAS: Use a rolling hash + mask instead of substring() to avoid O(n*k) string work; the early length check short-circuits impossible cases. */
