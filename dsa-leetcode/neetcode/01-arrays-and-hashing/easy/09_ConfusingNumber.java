/*
Problem 09: Confusing Number  [Arrays & Hashing | Easy]
LeetCode: 1056 - https://leetcode.com/problems/confusing-number/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer n, return true if it is a confusing number, otherwise false.
We can rotate digits of a number by 180 degrees to form new digits:
  0->0, 1->1, 6->9, 8->8, 9->6 are valid; 2,3,4,5,7 become invalid when rotated.
A confusing number is one that, after rotating all its digits 180 degrees, becomes a
DIFFERENT number with every digit still valid. Leading zeros after rotation are ignored
(e.g. rotating 8000 gives 0008, treated as 8).

Constraints:
  - 0 <= n <= 10^9

Example:
  Input:  n = 89
  Output: true   (89 rotated -> 68, which is valid and 68 != 89)
  Note:   11 -> false (rotates to 11, valid but unchanged); 25 -> false (5 is invalid).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A simple approach is to convert n to a string, reverse it, and map each character to its
rotated counterpart using a lookup; if any digit is unmappable the number is not
confusing. Build the rotated string, strip leading zeros, parse it back to a number, and
compare to the original. This is correct, O(d) time over d digits, but uses O(d) string
space and involves reversing plus re-parsing, which is more moving parts than needed.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that processing digits from least significant to most significant and
appending each rotated digit naturally builds the rotated number in the correct order,
no string reversal required. I peel digits off n with %10 and /10, look up each digit's
rotation in a fixed map, bail out immediately if a digit is invalid, and accumulate the
rotated value as rotated = rotated*10 + mappedDigit. At the end the number is confusing
iff every digit was valid AND rotated != original. O(d) time, O(1) space.
*/

class ConfusingNumber {

    public boolean confusingNumber(int n) {
        // rotation[d] = digit that d becomes after a 180-degree rotation; -1 means invalid.
        int[] rotation = {0, 1, -1, -1, -1, -1, 9, -1, 8, 6};
        long rotated = 0;          // built-up rotated number (long avoids overflow for n up to 10^9)
        int original = n;          // remember the original to compare against later
        while (n > 0) {            // peel digits from least to most significant
            int digit = n % 10;    // current rightmost digit
            if (rotation[digit] == -1) return false; // 2,3,4,5,7 make the whole number invalid
            // Appending the rotated digit here reproduces the correct rotated order automatically.
            rotated = rotated * 10 + rotation[digit];
            n /= 10;               // drop the processed digit
        }
        return rotated != original; // valid digits AND the value actually changed -> confusing
    }

    public static void main(String[] args) {
        ConfusingNumber sol = new ConfusingNumber();
        System.out.println(sol.confusingNumber(89)); // true  (-> 68)
        System.out.println(sol.confusingNumber(11)); // false (-> 11, unchanged)
        System.out.println(sol.confusingNumber(25)); // false (5 is invalid)
    }
}

/* COMPLEXITY: Time O(d) over digits, Space O(1).  TIPS/GOTCHAS: Building right-to-left removes the need to reverse; n=0 rotates to 0 (returns false, not confusing). A digit in {2,3,4,5,7} immediately disqualifies the number. */
