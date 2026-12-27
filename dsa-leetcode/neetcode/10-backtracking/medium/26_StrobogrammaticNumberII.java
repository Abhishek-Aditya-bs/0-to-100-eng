/*
Problem 26: Strobogrammatic Number II  [Backtracking | Medium]
LeetCode: 247 - https://leetcode.com/problems/strobogrammatic-number-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A strobogrammatic number is a number that looks the same when rotated 180
degrees (turned upside down). Given an integer n, return all strobogrammatic
numbers that are of length n. You may return the answer in any order.

The valid digit rotations are:
  0->0, 1->1, 6->9, 8->8, 9->6  (2,3,4,5,7 are NOT strobogrammatic).
Numbers of length n must not have a leading zero (except the single number "0"
when n == 1).

Constraints:
  - 1 <= n <= 14

Example:
  Input:  n = 2
  Output: ["11","69","88","96"]
  Explanation: "00" is excluded because of the leading zero.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Naively, generate every n-digit string over digits 0-9 (10^n strings), then for
each check whether reversing and mapping each digit gives back the same string,
and discard ones with a leading zero. That is O(10^n * n) which explodes quickly
(n up to 14 => 10^14). It also wastes time on the 5 digits that can never appear.

--- OPTIMAL (how I'd explain it in an interview) ---
Build the number from the outside in, two characters at a time. A valid pair at
the outer positions must be one of {(0,0),(1,1),(6,9),(8,8),(9,6)}. Recurse on
the inner length n-2. Base cases: length 0 -> the empty string; length 1 -> the
self-symmetric digits "0","1","8" (the middle digit). The crucial rule: at the
OUTERMOST layer we must skip the (0,0) pair to avoid leading zeros (unless that
layer is also the whole single-digit case). This generates exactly the valid set,
roughly O(5^(n/2)) results — only the achievable numbers, nothing wasted.
*/

import java.util.ArrayList;
import java.util.List;

class StrobogrammaticNumberII {

    public List<String> findStrobogrammatic(int n) {
        // helper(n, n): second arg is the original total length, used to know
        // when we're at the outermost layer (to forbid leading zeros).
        return helper(n, n);
    }

    private List<String> helper(int remaining, int total) {
        // Base case: empty middle.
        if (remaining == 0) {
            List<String> base = new ArrayList<>();
            base.add("");
            return base;
        }
        // Base case: single middle digit must be self-symmetric.
        if (remaining == 1) {
            List<String> base = new ArrayList<>();
            base.add("0"); base.add("1"); base.add("8");
            return base;
        }

        // Build inner part first, then wrap each with a valid outer pair.
        List<String> inner = helper(remaining - 2, total);
        List<String> result = new ArrayList<>();

        for (String mid : inner) {
            // (0,0) is only allowed when NOT at the outermost layer (no leading zero).
            if (remaining != total) result.add("0" + mid + "0");
            result.add("1" + mid + "1");
            result.add("6" + mid + "9");
            result.add("8" + mid + "8");
            result.add("9" + mid + "6");
        }
        return result;
    }

    public static void main(String[] args) {
        StrobogrammaticNumberII sol = new StrobogrammaticNumberII();
        System.out.println(sol.findStrobogrammatic(2)); // [11, 69, 88, 96]
        System.out.println(sol.findStrobogrammatic(1)); // [0, 1, 8]
    }
}

/* COMPLEXITY: Time O(n * 5^(n/2)) to build/concatenate all results, Space same
   for the output list + recursion depth O(n).
   TIPS/GOTCHAS: The (remaining != total) check forbids leading zeros at the
   outer layer only. Remember "6<->9" swap and that 2,3,4,5,7 are invalid. */
