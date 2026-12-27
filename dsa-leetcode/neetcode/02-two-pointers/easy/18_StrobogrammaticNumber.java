/*
Problem 18: Strobogrammatic Number  [Two Pointers | Easy]
LeetCode: 246 - https://leetcode.com/problems/strobogrammatic-number/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string num which represents an integer, return true if num is a strobogrammatic
number. A strobogrammatic number is a number that looks the same when rotated 180
degrees (looked at upside down). For example, "69", "88", and "818" are strobogrammatic.
Valid rotatable digits and their 180-degree mappings are: 0<->0, 1<->1, 6<->9, 8<->8,
9<->6. Digits 2, 3, 4, 5, 7 have no valid rotation.

Constraints:
  1 <= num.length <= 50
  num consists of only digits.
  num does not contain any leading zeros except for zero itself.

Example:
  Input:  num = "69"
  Output: true
  (Rotating "69" 180 degrees yields "69" again.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build the rotated number: map each digit to its 180-degree counterpart (failing if any
digit isn't rotatable), then reverse the mapped sequence to account for the flip, and
compare the result string to the original. This is O(n) time but allocates an extra
string (or StringBuilder) of length n, so O(n) extra space, and does a separate compare
pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Two pointers from both ends moving inward. For position i paired with position n-1-i,
the left digit must rotate to exactly the right digit (using the fixed map). At each
step check that the left digit is rotatable and that its rotation equals the right
digit; if not, return false. The middle digit of an odd-length string pairs with itself,
so it must be one of {0,1,8}. The pointer comparison naturally enforces both the digit
transformation and the positional reversal in O(n) time with O(1) extra space.
*/

class StrobogrammaticNumber {

    public boolean isStrobogrammatic(String num) {
        // index = a digit char (0-9); value = its 180-degree rotation, or 'x' if invalid
        char[] rotate = {'0', '1', 'x', 'x', 'x', 'x', '9', 'x', '8', '6'};

        int left = 0, right = num.length() - 1;
        while (left <= right) {
            char l = num.charAt(left);
            char r = num.charAt(right);
            char rotatedLeft = rotate[l - '0']; // what l becomes when rotated

            // l must be rotatable AND must rotate into exactly the right-side digit
            if (rotatedLeft == 'x' || rotatedLeft != r) {
                return false;
            }
            left++;
            right--;
        }
        return true;
    }

    public static void main(String[] args) {
        StrobogrammaticNumber sol = new StrobogrammaticNumber();
        System.out.println(sol.isStrobogrammatic("69"));  // true
        System.out.println(sol.isStrobogrammatic("818")); // true (middle 1 rotates to itself)
        System.out.println(sol.isStrobogrammatic("962")); // false (2 not rotatable)
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed-size map). TIPS/GOTCHAS: left <= right (not
   <) so the middle char of odd-length strings is validated against itself; only 0,1,8
   map to themselves, while 6<->9 must appear on opposite ends. */
