/*
Problem 40: Minimum Number of Swaps to Make The String Balanced  [Arrays & Hashing | Medium]
LeetCode: 1963 - https://leetcode.com/problems/minimum-number-of-swaps-to-make-the-string-balanced/

--- PROBLEM STATEMENT ---
You are given a 0-indexed string s of even length n. The string consists of exactly n/2
opening brackets '[' and n/2 closing brackets ']'. A string is balanced if every prefix has
no more closing than opening brackets and it forms valid nested/sequential brackets. In one
operation you may swap any two characters (any positions). Return the minimum number of swaps
to make s balanced.

Constraints:
- n == s.length, 2 <= n <= 10^6, n is even
- s has exactly n/2 '[' and n/2 ']'.

Example:
Input:  s = "][]["
Output: 1
(Swap index 0 and 3 -> "[[]]" which is balanced. One swap suffices.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea repeatedly scans for the first unmatched ']' and swaps it with some later '['
to fix one mismatch at a time, re-scanning after each swap to recount imbalance. Each pass
is O(n) and you might do up to O(n) passes, giving O(n^2). Another naive variant tries all
swap pairs and re-checks balance, which is even worse. These are correct but unnecessarily
expensive for n up to 10^6.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: track the running balance, treating '[' as +1 and ']' as -1. The only thing
that breaks balance is when closing brackets outnumber opening ones in a prefix. Count the
maximum "deficit" — the number of unmatched closing brackets at the worst point (or just the
current unmatched-close count whenever it goes negative). A single swap of a far-apart pair
fixes TWO unmatched brackets at once, so the answer is ceil(unmatchedClose / 2), i.e.
(unmatchedClose + 1) / 2. One O(n) pass, O(1) space.
*/

class MinimumNumberOfSwapsToMakeTheStringBalanced {
    public int minSwaps(String s) {
        int balance = 0;        // running open-minus-close balance for current prefix
        int unmatched = 0;      // peak number of unmatched closing brackets

        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '[') {
                balance++;      // an opening bracket can match a pending close
            } else {
                balance--;      // a closing bracket
                if (balance < 0) {
                    unmatched++;    // this ']' is currently unmatched
                    balance = 0;    // reset; this deficit is "noted" and will be fixed by a swap
                }
            }
        }

        // each swap repairs two unmatched closing brackets -> ceil(unmatched / 2)
        return (unmatched + 1) / 2;
    }

    public static void main(String[] args) {
        MinimumNumberOfSwapsToMakeTheStringBalanced sol = new MinimumNumberOfSwapsToMakeTheStringBalanced();
        System.out.println(sol.minSwaps("]["));     // expected 1
        System.out.println(sol.minSwaps("]]][[["));  // expected 2
        System.out.println(sol.minSwaps("[]"));      // expected 0 (already balanced)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: One swap fixes two mismatches, hence ceil(unmatched/2) = (unmatched+1)/2.
   Reset balance to 0 when it dips negative so you count distinct unmatched closers. */
